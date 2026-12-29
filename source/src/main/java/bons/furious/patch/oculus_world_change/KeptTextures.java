package bons.furious.patch.oculus_world_change;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.texture.CustomTextureData;
import net.irisshaders.iris.targets.backed.NativeImageBackedCustomTexture;
import net.minecraft.Util;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_custom_textures_kept (Iris 1.8.12; client; since 1.1.4).
 * Idea: ours.
 *
 * What Iris does. Every shader pipeline has its own copies of the shader pack's PNG textures. Entering a world throws the old
 * pipeline away and builds a new one, so each time the same files are unpacked on the render thread and sent to the graphics card
 * again: 0.9 seconds with a pack whose sky textures are large. The unpacked pictures stay in memory next to the uploaded ones.
 *
 * What the switch does. A texture stays on the graphics card when its pipeline goes and is handed to the next pipeline that asks for
 * the same bytes with the same filter settings. When another shader pack is loaded, textures it does not have are released before its
 * own come; after a new pipeline stands, everything nobody uses goes (shaders off). The unpacked picture is freed as soon as the
 * graphics card has it. When a shader pack is loaded, its pictures are unpacked in the background, so the first pipeline does not
 * wait for all of them either.
 *
 * Nothing changes a texture after its upload (it is only bound and sampled), so the shared one is what a new copy would be. Raw
 * textures, the light map and resource textures keep Iris' own path.
 *
 * Ported to 1.21.1: Iris 1.8.12 hands the noise texture on as an object that may be null (an Optional in Oculus) and knows one more kind of raw
 * texture, which stays with Iris. PNG textures are made, uploaded and closed by the same code.
 *
 * -Dbons_and_furious.shaderTextures=false switches it off. -Dbons_and_furious.shaderTextures.verify=true (verification runs): every
 * texture handed on is read back from the graphics card and compared with a freshly unpacked picture.
 */
public final class KeptTextures {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "oculus_custom_textures_kept";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.shaderTextures", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.shaderTextures.verify");
    public static final AtomicLong MADE = new AtomicLong(), REUSED = new AtomicLong(), RELEASED = new AtomicLong(), AHEAD_USED = new AtomicLong(), VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong();

    /** What decides how a PNG texture looks: its file and Iris' two filter flags. */
    private static final class Key {
        final byte[] content;
        final boolean blur, clamp;
        final int hash;

        Key(CustomTextureData.PngData data) {
            content = data.getContent();
            blur = data.getFilteringData().shouldBlur();
            clamp = data.getFilteringData().shouldClamp();
            hash = sample(content) * 4 + (blur ? 2 : 0) + (clamp ? 1 : 0);
        }

        /** The length and 256 bytes spread over the file: enough to tell pictures apart; equals compares every byte. */
        private static int sample(byte[] b) {
            int h = b.length;
            for (int i = 0, n = Math.min(b.length, 256); i < n; i++) h = 31 * h + b[(int) ((long) i * b.length / n)];
            return h;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && k.hash == hash && k.blur == blur && k.clamp == clamp && (k.content == content || Arrays.equals(k.content, content));
        }
    }

    private static final class Kept {
        final Key key;
        final NativeImageBackedCustomTexture texture;
        int users;

        Kept(Key key, NativeImageBackedCustomTexture texture) {
            this.key = key;
            this.texture = texture;
        }
    }

    // the render thread's
    private static final Map<CustomTextureData.PngData, Key> KEYS = new WeakHashMap<>();
    private static final Map<Key, Kept> BY_KEY = new HashMap<>();
    private static final Map<AbstractTexture, Kept> BY_TEXTURE = new IdentityHashMap<>();
    private static final Map<Key, Picture> AHEAD = new HashMap<>();
    /** Something may be left over: looked at when the next pipeline stands. */
    private static boolean leftovers;
    private static boolean announced;

    private KeptTextures() {}

    /** CustomTextureManager.createCustomTexture: the texture for a PNG; stock makes a new one. */
    public static NativeImageBackedCustomTexture use(CustomTextureData.PngData data, Supplier<NativeImageBackedCustomTexture> stock) {
        if (!enabled || data == null || data.getContent() == null || data.getFilteringData() == null) return stock.get();
        Key key = KEYS.computeIfAbsent(data, Key::new);
        Kept kept = BY_KEY.get(key);
        if (kept == null) {
            NativeImageBackedCustomTexture made = stock.get();
            NativeImage picture = made.getPixels();
            if (picture != null) picture.close();                      // the card has it; DynamicTexture.close still releases the texture
            MADE.incrementAndGet();
            kept = new Kept(key, made);
            BY_KEY.put(key, kept);
            BY_TEXTURE.put(made, kept);
        } else {
            REUSED.incrementAndGet();
            if (!announced) {
                announced = true;
                LOGGER.info("Bons and Furious: {} applies{}", KEY, VERIFY ? " - verification on" : "");
            }
            if (VERIFY) Verify.compare(kept.texture, data);
        }
        kept.users++;
        leftovers = true;
        return kept.texture;
    }

    /** CustomTextureManager.destroy: true when the texture is one of ours; its pipeline gives it back instead of closing it. */
    public static boolean giveBack(AbstractTexture texture) {
        Kept kept = BY_TEXTURE.get(texture);
        if (kept == null) return false;
        if (kept.users > 0) kept.users--;
        leftovers = true;
        return true;
    }

    /** PipelineManager.preparePipeline, every frame: once after a change, everything no pipeline uses goes. */
    public static void pipelineStands() {
        if (!leftovers) return;
        leftovers = false;
        release(Set.of());
        if (!AHEAD.isEmpty()) {
            List<Picture> unused = new ArrayList<>(AHEAD.values());
            AHEAD.clear();
            unused.forEach(Picture::drop);
        }
    }

    /** Textures no pipeline uses leave the card, except these. */
    private static void release(Set<Key> wanted) {
        for (Iterator<Kept> i = BY_KEY.values().iterator(); i.hasNext(); ) {
            Kept k = i.next();
            if (k.users > 0 || wanted.contains(k.key)) continue;
            i.remove();
            BY_TEXTURE.remove(k.texture);
            k.texture.close();
            RELEASED.incrementAndGet();
        }
    }

    // ---- unpacking ahead

    /** End of ShaderPack's constructor: its PNG textures that are not on the card yet are unpacked in the background. */
    public static void packLoaded(ShaderPack pack) {
        if (!enabled || !RenderSystem.isOnRenderThreadOrInit()) return;
        try {
            Set<Key> wanted = new HashSet<>();
            pack.getCustomTextureDataMap().values().forEach(m -> collect(m, wanted));
            collect(pack.getIrisCustomTextureDataMap(), wanted);
            collect(pack.getCustomNoiseTexture(), wanted);              // null: the pack has none
            release(wanted);                                           // Iris.reload has destroyed the old pipelines: never two packs' textures on the card
            for (Iterator<Map.Entry<Key, Picture>> i = AHEAD.entrySet().iterator(); i.hasNext(); ) {
                Map.Entry<Key, Picture> e = i.next();
                if (wanted.contains(e.getKey())) continue;
                i.remove();
                e.getValue().drop();
            }
            for (Key k : wanted) {
                if (BY_KEY.containsKey(k) || AHEAD.containsKey(k)) continue;
                Picture job = new Picture(k.content);
                AHEAD.put(k, job);
                Util.backgroundExecutor().execute(job);
            }
            leftovers = true;
        } catch (RuntimeException e) {
            LOGGER.warn("Bons and Furious: {}: nothing is unpacked ahead ({})", KEY, e.toString());
        }
    }

    private static void collect(Object2ObjectMap<String, CustomTextureData> from, Set<Key> into) {
        from.values().forEach(d -> collect(d, into));
    }

    private static void collect(CustomTextureData d, Set<Key> into) {
        if (d instanceof CustomTextureData.PngData p && p.getContent() != null && p.getFilteringData() != null) into.add(KEYS.computeIfAbsent(p, Key::new));
    }

    /** What NativeImageBackedCustomTexture.create does. */
    private static NativeImage unpack(byte[] content) throws java.io.IOException {
        ByteBuffer buffer = ByteBuffer.allocateDirect(content.length);
        buffer.put(content);
        buffer.flip();
        return NativeImage.read(buffer);
    }

    /** NativeImageBackedCustomTexture.create: the picture unpacked ahead, or null (Iris unpacks it, and reports a damaged file itself). */
    public static NativeImage unpackedAhead(byte[] content) {
        if (AHEAD.isEmpty()) return null;
        for (Iterator<Map.Entry<Key, Picture>> i = AHEAD.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<Key, Picture> e = i.next();
            byte[] c = e.getKey().content;
            if (c != content && !Arrays.equals(c, content)) continue;  // the same file can be read more than once
            i.remove();
            NativeImage picture = e.getValue().take();
            if (picture != null) AHEAD_USED.incrementAndGet();
            return picture;
        }
        return null;
    }

    /** One picture unpacked in the background, or by the render thread when no other thread has begun with it. */
    private static final class Picture implements Runnable {
        private static final int WAITING = 0, WORKING = 1, DONE = 2, DROPPED = 3;
        private final byte[] content;
        private NativeImage image;
        private int state;

        Picture(byte[] content) {
            this.content = content;
        }

        @Override
        public void run() {
            synchronized (this) {
                if (state != WAITING) return;
                state = WORKING;
            }
            NativeImage made = null;
            try {
                made = unpack(content);
            } catch (Throwable t) {
                // a damaged file, or no memory: Iris unpacks it itself and says so
            }
            synchronized (this) {
                if (state == WORKING) {
                    image = made;
                    state = DONE;
                    notifyAll();
                    return;
                }
            }
            if (made != null) made.close();                            // dropped in the meantime
        }

        /** The picture, now the caller's; null when unpacking failed. */
        NativeImage take() {
            run();
            boolean interrupted = false;
            NativeImage out;
            synchronized (this) {
                while (state == WORKING) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
                out = image;
                image = null;
            }
            if (interrupted) Thread.currentThread().interrupt();
            return out;
        }

        /** Nobody asked for it. */
        void drop() {
            NativeImage left;
            synchronized (this) {
                left = image;
                image = null;
                state = DROPPED;
            }
            if (left != null) left.close();
        }
    }

    /** Verification runs: reads the texture back (OpenGL 4.5) and compares it with the file. */
    private static final class Verify {
        static void compare(NativeImageBackedCustomTexture texture, CustomTextureData.PngData data) {
            try (NativeImage fresh = unpack(data.getContent())) {
                int w = fresh.getWidth(), h = fresh.getHeight(), id = texture.getId();
                ByteBuffer there = org.lwjgl.system.MemoryUtil.memAlloc(w * h * 4);
                boolean same;
                try {
                    org.lwjgl.opengl.GL45C.glGetTextureImage(id, 0, org.lwjgl.opengl.GL11C.GL_RGBA, org.lwjgl.opengl.GL11C.GL_UNSIGNED_BYTE, there);
                    same = org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(id, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_WIDTH) == w
                            && org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri(id, 0, org.lwjgl.opengl.GL11C.GL_TEXTURE_HEIGHT) == h;
                    for (int y = 0; same && y < h; y++) for (int x = 0; same && x < w; x++) same = there.getInt(4 * (y * w + x)) == fresh.getPixelRGBA(x, y);
                } finally {
                    org.lwjgl.system.MemoryUtil.memFree(there);
                }
                boolean blur = data.getFilteringData().shouldBlur(), clamp = data.getFilteringData().shouldClamp();
                same &= !blur || org.lwjgl.opengl.GL45C.glGetTextureParameteri(id, org.lwjgl.opengl.GL11C.GL_TEXTURE_MAG_FILTER) == org.lwjgl.opengl.GL11C.GL_LINEAR;
                same &= !clamp || org.lwjgl.opengl.GL45C.glGetTextureParameteri(id, org.lwjgl.opengl.GL11C.GL_TEXTURE_WRAP_S) == org.lwjgl.opengl.GL12C.GL_CLAMP_TO_EDGE;
                long n = VERIFIED.incrementAndGet();
                if (!same) DIFFERENT.incrementAndGet();
                LOGGER.info("Bons and Furious: {} verify: {} x {} texture {} ({} compared, {} different)", KEY, w, h, same ? "is the file" : "DIFFERS", n, DIFFERENT.get());
            } catch (Exception e) {
                LOGGER.warn("Bons and Furious: {} verify failed", KEY, e);
            }
        }
    }
}
