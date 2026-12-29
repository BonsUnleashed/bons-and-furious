package bons.furious.patch.vanilla_parallel_mipmaps;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.ClientHooks;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_parallel_mipmaps (Minecraft 1.21.1 with NeoForge 21.1.252, client; since 1.1.3). No
 * Minecraft code here.
 *
 * What Minecraft does. When an atlas has been laid out (SpriteLoader.stitch), one task on the reload's worker pool makes the
 * smaller copies (mip levels) of every sprite of the atlas, one sprite after another. The block atlas has tens of thousands of
 * sprites, so the whole reload waits for one thread while the other workers have nothing left to do.
 *
 * What the switch does. The same task, on the same pool, at the same moment, puts the sprites in runs and offers copies of itself
 * to the pool; every thread that takes one works on the next open run. The task itself works too and never waits for the others,
 * so a pool of one thread, or a pool that is busy, does everything in the first task as before. Whoever finishes the last run
 * completes the future Minecraft waits for.
 *
 * Why the result is identical. A sprite's levels are made from its own picture only: MipmapGenerator reads the picture and a table
 * that never changes and writes new pictures that belong to this sprite, and the sprite's one field. Each sprite is still handled
 * by Minecraft's own code for it (the body of its loop), once. Minecraft already runs this code for several atlases at the same
 * time on the same pool. If two sprites share one SpriteContents, or anything else about the list is unusual, the loop runs as it
 * was, in one task. If a sprite fails, the failure of the first one in Minecraft's order is reported, as in the loop: every
 * sprite before it is still handled, and no new work is started behind it.
 *
 * -Dbons_and_furious.parallelMipmaps=false switches it off at run time.
 * -Dbons_and_furious.parallelMipmaps.verify=true (verification runs): afterwards every sprite's levels are made once more on one
 * thread and compared pixel by pixel; differences are logged and counted, a summary is printed at exit. NeoForge makes as many levels
 * for every sprite as the atlas has, but fills only those the sprite's size allows (ClientHooks.getMaxMipmapLevel); the
 * others, of 8 x 8 or 9 x 15 sprites for example, hold whatever was in that memory before, with and without this switch. Their
 * number and size are checked like the rest; their content is counted on its own, next to how often two results of Minecraft's own
 * code differ there.
 *
 * Ported to 1.21.1: the task and its loop are the same; NeoForge's limit of levels per sprite is in ClientHooks now.
 */
public final class ParallelMipmaps {
    static final String KEY = "vanilla_parallel_mipmaps";
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.parallelMipmaps", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.parallelMipmaps.verify");
    /** Atlases split, their sprites, runs taken by a second thread; sprites compared by the verification, sprites that differed. */
    public static final LongAdder ATLASES = new LongAdder(), SPRITES = new LongAdder(), SHARED_RUNS = new LongAdder(), COMPARED = new LongAdder(), DIFFERENCES = new LongAdder();
    /** Verification: levels compared that NeoForge fills; levels it leaves unfilled, of them not as here, and not the same when Minecraft's code runs twice. */
    public static final LongAdder FILLED = new LongAdder(), UNFILLED = new LongAdder(), UNFILLED_OTHER = new LongAdder(), UNFILLED_TWICE = new LongAdder();
    /** Fewer picture pixels than this are not worth a second thread; a run has at least this many. */
    static final long RUN_PIXELS = 32768;
    private static volatile boolean announced;

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": atlases " + ATLASES.sum() + ", sprites " + SPRITES.sum()
                    + ", runs taken by other threads " + SHARED_RUNS.sum() + ", sprites compared " + COMPARED.sum() + ", differences " + DIFFERENCES.sum()
                    + ", filled levels compared " + FILLED.sum() + ", levels NeoForge leaves unfilled " + UNFILLED.sum() + ", their leftover memory not as here in " + UNFILLED_OTHER.sum()
                    + ", not the same in two runs of Minecraft's own code in " + UNFILLED_TWICE.sum())));
        }
    }

    private ParallelMipmaps() {
    }

    /**
     * SpriteLoader.stitch: its {@code CompletableFuture.runAsync(loop, executor)}. {@code one} is the body of that loop for one
     * sprite (Minecraft's own lambda, with whatever another mod changed in it).
     */
    public static CompletableFuture<Void> run(Runnable loop, Executor executor, Map<ResourceLocation, TextureAtlasSprite> sprites, int level, Consumer<TextureAtlasSprite> one,
                                              Operation<CompletableFuture<Void>> original) {
        if (!enabled || sprites == null || sprites.size() < 2) return original.call(loop, executor);
        Job job = new Job(loop, executor, sprites, level, one);
        CompletableFuture<Void> task = original.call(job, executor);
        if (task == null) return null;
        // Another mod's change to this call stays in effect: what it adds behind the task is waited for, and when it did the work
        // itself and never ran our task there is nothing left to wait for.
        return task.thenCompose(v -> job.started ? job.done : CompletableFuture.completedFuture(null));
    }

    static int threads(Executor executor) {
        if (executor instanceof ForkJoinPool pool) return pool.getParallelism();
        if (executor instanceof ThreadPoolExecutor pool) return pool.getMaximumPoolSize();
        return Runtime.getRuntime().availableProcessors();
    }

    private static final class Job implements Runnable {
        final CompletableFuture<Void> done = new CompletableFuture<>();
        private final Runnable loop;
        private final Executor executor;
        private final Map<ResourceLocation, TextureAtlasSprite> map;
        private final int level;
        private final Consumer<TextureAtlasSprite> one;
        private TextureAtlasSprite[] sprites;
        /** Run r is sprites[starts[r]] up to, not including, sprites[starts[r + 1]]. */
        private int[] starts;
        private int runs;
        private final AtomicInteger next = new AtomicInteger(), left = new AtomicInteger();
        volatile boolean started;
        private volatile int failedAt = Integer.MAX_VALUE;
        private Throwable failure;

        Job(Runnable loop, Executor executor, Map<ResourceLocation, TextureAtlasSprite> map, int level, Consumer<TextureAtlasSprite> one) {
            this.loop = loop;
            this.executor = executor;
            this.map = map;
            this.level = level;
            this.one = one;
        }

        /** Minecraft's task. */
        @Override
        public void run() {
            this.started = true;
            int helpers;
            try {
                helpers = this.plan();
            } catch (Throwable t) {   // whatever is wrong with the list, the loop will meet it in its own order
                helpers = 0;
            }
            if (helpers <= 0) {
                try {
                    this.loop.run();
                } catch (Throwable t) {
                    this.fail(t);
                    return;
                }
                this.done.complete(null);
                return;
            }
            if (!announced) {
                announced = true;
                LOGGER.info("Bons and Furious: {} makes the mip levels of an atlas on several workers{}", KEY, VERIFY ? " - verification on" : "");
            }
            ATLASES.increment();
            SPRITES.add(this.sprites.length);
            for (int i = 0; i < helpers; i++) {
                try {
                    this.executor.execute(() -> this.work(true));
                } catch (RuntimeException e) {   // the pool takes no more tasks: this one does the rest
                    break;
                }
            }
            this.work(false);
        }

        /** Fills sprites and starts; the number of helpers to ask for, 0 to run the loop as it is. */
        private int plan() {
            int threads = threads(this.executor);
            if (threads < 2) return 0;
            TextureAtlasSprite[] list = this.map.values().toArray(new TextureAtlasSprite[0]);
            Set<SpriteContents> seen = Collections.newSetFromMap(new IdentityHashMap<>(list.length * 2));
            long[] pixels = new long[list.length];
            long total = 0;
            for (int i = 0; i < list.length; i++) {
                SpriteContents contents = list[i].contents();
                if (!seen.add(contents)) return 0;
                NativeImage picture = contents.byMipLevel[0];
                total += pixels[i] = (long) picture.getWidth() * picture.getHeight();
            }
            if (total < 2 * RUN_PIXELS) return 0;
            long size = Math.max(RUN_PIXELS, total / (threads * 8L));
            int[] at = new int[list.length + 1];
            int count = 0;
            long sum = 0;
            for (int i = 0; i < list.length; i++) {
                if (sum == 0) at[count++] = i;
                sum += Math.max(1, pixels[i]);
                if (sum >= size) sum = 0;
            }
            at[count] = list.length;
            this.sprites = list;
            this.starts = at;
            this.runs = count;
            this.left.set(count);
            return Math.min(count, threads) - 1;
        }

        private void work(boolean helper) {
            for (int run; (run = this.next.getAndIncrement()) < this.runs; ) {
                for (int i = this.starts[run], end = this.starts[run + 1]; i < end && i < this.failedAt; i++) {
                    try {
                        this.one.accept(this.sprites[i]);
                    } catch (Throwable t) {
                        this.failed(i, t);
                    }
                }
                if (helper) SHARED_RUNS.increment();
                if (this.left.decrementAndGet() == 0) this.finish();
            }
        }

        private synchronized void failed(int sprite, Throwable t) {
            if (sprite < this.failedAt) {
                this.failure = t;
                this.failedAt = sprite;
            }
        }

        private void finish() {
            Throwable t;
            synchronized (this) {
                t = this.failure;
            }
            if (t != null) {
                this.fail(t);
                return;
            }
            if (VERIFY) this.verify();
            this.done.complete(null);
        }

        /** As CompletableFuture.runAsync reports what its task threw. */
        private void fail(Throwable t) {
            this.done.completeExceptionally(t instanceof CompletionException ? t : new CompletionException(t));
        }

        private void verify() {
            for (TextureAtlasSprite sprite : this.sprites) {
                SpriteContents contents = sprite.contents();
                NativeImage[] mine = contents.byMipLevel;
                COMPARED.increment();
                String wrong = null;
                NativeImage[] again = null, twice = null;
                try {
                    int filled = ClientHooks.getMaxMipmapLevel(mine[0].getWidth(), mine[0].getHeight());
                    again = MipmapGenerator.generateMipLevels(new NativeImage[] {mine[0]}, this.level);
                    if (again.length != mine.length) wrong = "levels " + mine.length + " against " + again.length;
                    for (int i = 1; wrong == null && i < mine.length; i++) {
                        if (i <= filled) {
                            FILLED.increment();
                            wrong = difference(mine[i], again[i], i);
                            continue;
                        }
                        if (mine[i].getWidth() != again[i].getWidth() || mine[i].getHeight() != again[i].getHeight()) {
                            wrong = "size of level " + i;
                            continue;
                        }
                        if (twice == null) twice = MipmapGenerator.generateMipLevels(new NativeImage[] {mine[0]}, this.level);
                        UNFILLED.increment();
                        if (difference(mine[i], again[i], i) != null) UNFILLED_OTHER.increment();
                        if (difference(twice[i], again[i], i) != null) UNFILLED_TWICE.increment();
                    }
                } catch (Throwable t) {
                    wrong = t.toString();
                } finally {
                    for (int i = 1; again != null && i < again.length; i++) again[i].close();
                    for (int i = 1; twice != null && i < twice.length; i++) twice[i].close();
                }
                if (wrong == null) continue;
                DIFFERENCES.increment();
                if (DIFFERENCES.sum() <= 20) LOGGER.warn("Bons and Furious: {} made {} differently: {}", KEY, contents.name(), wrong);
            }
        }

        private static String difference(NativeImage a, NativeImage b, int level) {
            if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return "size of level " + level;
            for (int y = 0; y < a.getHeight(); y++)
                for (int x = 0; x < a.getWidth(); x++)
                    if (a.getPixelRGBA(x, y) != b.getPixelRGBA(x, y)) return "level " + level + " at " + x + ", " + y;
            return null;
        }
    }
}
