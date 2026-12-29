package bons.furious.patch.climate_trace;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Bons and Furious switch vanilla_biome_fill_columns (Minecraft 1.21.1 world generation; both sides; since 1.1.4).
 *
 * <p>The biome step of a new chunk asks the biome source once per 4x4x4 cell: 1,536 times in a world 384 blocks high, 3,584 times in one 896 blocks high, most of them in open
 * sky. Each of those look-ups searches a tree of thousands of climate entries (with TerraBlender the tree of the place's region, picked by a map every thread shares). In a
 * column only the climate depth changes with the height, so {@link ColumnPlan} finds the answers of all its heights with a few look-ups, and the chunk's resolver hands them
 * out. Only for a chunk that takes its biomes straight from the generator's source (no blending with old terrain, no upgraded chunk), only for the thread that fills it.
 *
 * <p>Ported to 1.21.1: TerraBlender 4.1.0.8 copies the biome source for every chunk, so that each chunk has a region map of its own to ask instead of the shared one. The copy
 * has the same trees and a map made from the same seed, so it gives the same answers; with this resolver no copy is made and the few look-ups ask the original.
 *
 * <p>The biomes are the same, and so is what the look-ups leave behind: each climate tree remembers the entry this thread found last and prefers it when two are exactly as
 * near. {@link Leaves} sets it as each left-out search would have. An answer that depends on that memory (entries of different biomes exactly as near) is always asked for.
 *
 * <p>The first chunks of a run, and later one in many, are also done the original way and compared; a difference is logged and switches it off.
 * -Dbons_and_furious.biomeColumns=false turns it off; .metrics=true prints counts at JVM exit; .verify=true (rigs) compares every one and leaves nothing out.
 */
public final class BiomeColumns implements BiomeResolver {
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.biomeColumns.verify");
    static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.biomeColumns.metrics");
    /** Off after a difference (outside verify runs). */
    public static volatile boolean enabled = Trace.ENABLED && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.biomeColumns", "true"));
    /** Chunks done with plans / columns planned / looks made for them / cells answered / cells asked for after all / cells compared / differences. */
    public static final LongAdder CHUNKS = new LongAdder(), PLANS = new LongAdder(), LOOKS = new LongAdder(), CELLS = new LongAdder(), ASKED = new LongAdder(),
            CHECKED = new LongAdder(), WRONG = new LongAdder();
    private static final AtomicInteger CHUNK = new AtomicInteger(), ODD = new AtomicInteger();
    private static final int FIRST = 8, EVERY = 512;
    private static volatile boolean told;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_biome_fill_columns: chunks "
                    + CHUNKS.sum() + ", columns " + PLANS.sum() + ", looks " + LOOKS.sum() + ", cells answered " + CELLS.sum() + ", cells asked for "
                    + ASKED.sum() + ", cells compared " + CHECKED.sum() + ", different " + WRONG.sum() + "; look-ups made after all " + Trace.PAID.sum() + ", not needed "
                    + Trace.DROPPED.sum() + ", wrong " + Trace.WRONG.sum() + (VERIFY ? " (verify mode, nothing left out)" : "")), "Bons and Furious biome columns summary"));
        }
    }

    private final BiomeSource source;
    private final Thread thread = Thread.currentThread();
    private final int x, z, bottom, top;
    private final ColumnPlan[] plan = new ColumnPlan[16];
    private final Leaves leaves = new Leaves();
    private final boolean check;
    private Climate.Sampler sampler;

    private BiomeColumns(BiomeSource source, int x, int z, int bottom, int top, boolean check) {
        this.source = source;
        this.x = x;
        this.z = z;
        this.bottom = bottom;
        this.top = top;
        this.check = check;
    }

    /** The resolver a new chunk's biomes are filled with: this one when it can answer for the generator's own biome source, else the one it was going to use. */
    public static BiomeResolver of(BiomeResolver resolver, BiomeSource source, RandomState state, ChunkAccess chunk) {
        if (!enabled || resolver != source || !Chain.flat(state.sampler())) return resolver;
        if (!Chain.of(source).known) return resolver;
        ChunkPos pos = chunk.getPos();
        LevelHeightAccessor heights = chunk.getHeightAccessorForGeneration();
        int bottom = heights.getMinBuildHeight() >> 2, top = (heights.getMaxBuildHeight() >> 2) - 1;
        if (top - bottom < 3) return resolver;
        if (!told) {
            told = true;
            Trace.LOGGER.info("Bons and Furious: vanilla_biome_fill_columns applies (a new chunk's biomes are looked up a few times per column){}", VERIFY ? " - verify mode, nothing left out" : "");
        }
        int i = CHUNK.getAndIncrement();
        if (METRICS) CHUNKS.increment();
        return new BiomeColumns(source, pos.x << 2, pos.z << 2, bottom, top, VERIFY || i < FIRST || i % EVERY == 0);
    }

    @Override
    public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler s) {
        if (Thread.currentThread() != thread) return source.getNoiseBiome(qx, qy, qz, s);
        int cx = qx - x, cz = qz - z;
        if (sampler == null) sampler = s;
        if ((cx | cz) >>> 2 != 0 || qy < bottom || qy > top || s != sampler) {
            leaves.forget();
            return source.getNoiseBiome(qx, qy, qz, s);
        }
        try {
            ColumnPlan p = plan[cx << 2 | cz];
            if (p == null) plan[cx << 2 | cz] = p = plan(source, s, qx, qz, bottom, top);
            return cell(source, s, qx, qy, qz, p, leaves, check);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static ColumnPlan plan(BiomeSource source, Climate.Sampler sampler, int qx, int qz, int bottom, int top) throws Throwable {
        ColumnPlan p = new ColumnPlan(source, sampler, qx, qz, bottom, top, null);
        if (METRICS) {
            PLANS.increment();
            LOOKS.add(p.looks);
        }
        if (p.odd && ODD.incrementAndGet() == 64) {
            enabled = false;
            Trace.LOGGER.info("Bons and Furious: vanilla_biome_fill_columns is off for the rest of this run: the biome look-ups of this world cannot be followed");
        }
        return p;
    }

    private static Holder<Biome> cell(BiomeSource source, Climate.Sampler sampler, int qx, int qy, int qz, ColumnPlan p, Leaves leaves, boolean check) throws Throwable {
        ColumnPlan.Answer a = p.odd ? null : p.at(qy);
        if (a == null || !a.firm) {
            leaves.forget();
            if (METRICS) ASKED.increment();
            return source.getNoiseBiome(qx, qy, qz, sampler);
        }
        if (METRICS) CELLS.increment();
        if (check) return compare(source, sampler, qx, qy, qz, a, leaves);
        leaves.after(a);
        return a.biome;
    }

    /** Makes the look-up as well: the same biome, the same trees asked, each of them left with the leaf the rule says. */
    private static Holder<Biome> compare(BiomeSource source, Climate.Sampler sampler, int qx, int qy, int qz, ColumnPlan.Answer a, Leaves leaves) throws Throwable {
        leaves.forget();
        Object[] want = new Object[a.tree.length];
        for (int i = 0; i < want.length; i++) {
            Trace.Owed owed = Trace.owed(a.tree[i]);
            if (owed != null && !owed.known) Trace.pay(a.tree[i], owed);
            want[i] = Trace.after(a.tree[i].bons$last().get(), a.near[i], a.near[i].length);
        }
        Holder<Biome> biome;
        String wrong = null;
        Trace.Look k = Trace.note();
        try {
            biome = source.getNoiseBiome(qx, qy, qz, sampler);
            if (biome != a.biome) wrong = "biome " + a.biome + " instead of " + biome;
            else if (k.n != want.length) wrong = k.n + " climate trees asked instead of " + want.length;
            else for (int i = 0; i < want.length && wrong == null; i++) {
                if (k.tree[i] != a.tree[i]) wrong = "another climate tree asked";
                else if (a.tree[i].bons$last().get() != want[i]) wrong = "a climate tree left at another entry";
            }
        } finally {
            k.close();
        }
        if (METRICS) CHECKED.increment();
        if (wrong != null) different(wrong, qx, qy, qz);
        return biome;
    }

    private static void different(String what, int qx, int qy, int qz) {
        WRONG.increment();
        if (WRONG.sum() <= 20) Trace.LOGGER.error("Bons and Furious: vanilla_biome_fill_columns: {} at quart {} {} {}{}", what, qx, qy, qz,
                VERIFY ? "" : "; it is off for the rest of this run, biomes are looked up as Minecraft does it");
        if (!VERIFY) enabled = false;
    }
}
