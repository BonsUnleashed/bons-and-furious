package bons.furious.patch.oculus_world_change;

import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.parameter.ComputeParameters;
import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import net.irisshaders.iris.pipeline.transform.parameter.GeometryInfoParameters;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import net.irisshaders.iris.pipeline.transform.parameter.SodiumParameters;
import net.irisshaders.iris.pipeline.transform.parameter.TextureStageParameters;
import net.irisshaders.iris.pipeline.transform.parameter.VanillaParameters;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_shader_text_saved (Oculus 1.8.0; client; since 1.1.4).
 * Idea: ours.
 *
 * What Oculus does. Every time a world is entered it builds the shader programs of that world. Before the driver sees them, each
 * source goes through a C preprocessor (JcppProcessor; the first time a world's programs are read) and through a parser that rewrites
 * it for the game (TransformPatcher; every time, because Oculus' own cache of its results never finds anything: the key it stores
 * changes while the program is patched). With a large shader pack that is seconds of pure text work for each world.
 *
 * What the switch does. Both steps are functions of their inputs. The results are kept: the last 400 patched programs in memory, as
 * many as Oculus' cache holds, and everything in one file, bons_and_furious_cache/shader_texts.bin, under the SHA-256 of all inputs:
 * the jars whose code does the work, the source, every definition, every parameter and the two settings the patcher reads on the side
 * (debug output, separate ambient occlusion). A changed shader pack, option, driver or Oculus version gives another key. The file is
 * never needed: without it, or when a record is damaged, Oculus does the work itself. It may be deleted at any time.
 *
 * Only a program that Oculus finished is kept; one that fails is patched again and fails again, with Oculus' own message. A
 * preprocessor message for a source that is not processed again (an #error or #warning line) is written to the log only the first time.
 *
 * It keeps out of the way (Oculus' code runs) when: the Oculus jar is not one that has been checked; another mod changes the patcher
 * or the preprocessor (checked and allowed: Bons Space Program's repair of Oculus' cache, Vivecraft while no headset is in use); the
 * parameters are of a kind nobody has read.
 *
 * -Dbons_and_furious.shaderTexts=false switches it off; .verify=true lets Oculus do the work as well and compares; .metrics=true
 * prints totals at the end; .file=<path> puts the file elsewhere, .file=none keeps everything in memory.
 */
public final class ShaderTexts {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "oculus_shader_text_saved";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.shaderTexts", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.shaderTexts.verify");
    public static final AtomicLong MEMORY = new AtomicLong(), FILE = new AtomicLong(), COMPUTED = new AtomicLong(), FILE_NANOS = new AtomicLong(), COMPUTED_NANOS = new AtomicLong();
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong(), REORDERED = new AtomicLong();
    /** A pack with programs of its own for 21 worlds makes about 90 MB; at the start of a game the newest half of this always stays (TextStore). */
    private static final long LIMIT = 256L << 20;
    private static final int KEPT = 400;                               // TransformPatcher's cache holds as many
    private static final PatchShaderType[] TYPES = PatchShaderType.values();

    /** A program to patch: its parameters as text and its sources. */
    private record Job(String how, String vertex, String geometry, String control, String evaluation, String fragment, String compute) {
        String source(int i) {
            return switch (i) {
                case 0 -> vertex;
                case 1 -> geometry;
                case 2 -> control;
                case 3 -> evaluation;
                case 4 -> fragment;
                default -> compute;
            };
        }
    }

    /** The answer: which kinds are in the map (a kind can be there without a text) and their texts. */
    private record Texts(int present, String[] text) {
        Map<PatchShaderType, String> map() {
            EnumMap<PatchShaderType, String> m = new EnumMap<>(PatchShaderType.class);
            for (int i = 0; i < TYPES.length; i++) if ((present >> i & 1) != 0) m.put(TYPES[i], text[i]);
            return m;
        }
    }

    private static final class Recent<K, V> extends LinkedHashMap<K, V> {
        private final int most;

        Recent(int most) {
            super(64, 0.75f, true);
            this.most = most;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return size() > most;
        }
    }

    /** What is known about the code, and the file (null: none). Without a digest of the code nothing is kept, in memory neither. */
    private record Ready(PatchCode code, TextStore store) {}

    private static final Map<Job, Texts> PATCHED = new Recent<>(KEPT);
    private static final Map<String, byte[]> DIGESTS = new Recent<>(2 * KEPT);
    private static volatile Ready ready;
    /** Oculus' parser has read sources whose finished programs are kept here: it need not remember them (ParserMemory). */
    static volatile boolean parsed;
    private static Object definesSeen;
    private static byte[] definesDigest;

    private ShaderTexts() {}

    // ---- the patcher

    /** TransformPatcher.transform and transformCompute: sources in the order of PatchShaderType; own = Oculus' cache, stock = its method. */
    public static Map<PatchShaderType, String> patched(String[] in, Parameters parameters, Map<?, ?> own, Supplier<Map<PatchShaderType, String>> stock) {
        Ready r = enabled && any(in) ? ready() : null;
        String how = r != null && r.code.digest != null ? describe(parameters) : null;
        if (how == null) return stock.get();
        Job job = new Job(how, in[0], in[1], in[2], in[3], in[4], in[5]);
        Texts found;
        synchronized (PATCHED) {
            found = PATCHED.get(job);
        }
        if (found != null) {
            if (VERIFY) return checked("in memory", found, own, stock);
            MEMORY.incrementAndGet();
            return found.map();
        }
        long t = System.nanoTime();
        TextStore.Key key = null;
        if (r.store != null) {
            key = key(r.code, job);
            byte[] kept = r.store.get(key);
            found = kept == null ? null : unpack(kept, TYPES.length);
        }
        if (found != null) {
            remember(job, found);
            if (VERIFY) return checked("from the file", found, own, stock);
            FILE.incrementAndGet();
            FILE_NANOS.addAndGet(System.nanoTime() - t);
            return found.map();
        }
        own.clear();                                                   // Oculus' key lacks two inputs: its cache must not answer for another setting
        parsed = true;
        Map<PatchShaderType, String> made = stock.get();
        COMPUTED.incrementAndGet();
        COMPUTED_NANOS.addAndGet(System.nanoTime() - t);
        if (made == null || made.getClass() != EnumMap.class) return made;
        Texts texts = texts(made);
        remember(job, texts);
        if (key != null) r.store.put(key, pack(texts));
        return made;
    }

    private static void remember(Job job, Texts texts) {
        synchronized (PATCHED) {
            PATCHED.put(job, texts);
        }
    }

    private static boolean any(String[] in) {
        for (String s : in) if (s != null) return true;
        return false;                                                  // no source at all: Oculus answers null
    }

    private static Texts texts(Map<PatchShaderType, String> made) {
        int present = 0;
        String[] text = new String[TYPES.length];
        for (Map.Entry<PatchShaderType, String> e : made.entrySet()) {
            present |= 1 << e.getKey().ordinal();
            text[e.getKey().ordinal()] = e.getValue();
        }
        return new Texts(present, text);
    }

    /** Everything the patcher reads apart from the sources, or null when these are parameters nobody has read. */
    private static String describe(Parameters p) {
        Class<?> c = p.getClass();
        if (c != VanillaParameters.class && c != SodiumParameters.class && c != TextureStageParameters.class && c != ComputeParameters.class && c != DHParameters.class) return null;
        Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures = p.getTextureMap();
        if (p.patch == null || textures == null) return null;
        StringBuilder b = new StringBuilder(160);
        b.append(c.getSimpleName()).append(' ').append(p.patch.name()).append(' ').append(p.getTextureStage());
        b.append(Iris.getIrisConfig().areDebugOptionsEnabled() ? " indented" : " simple");
        AlphaTest alpha = p.getAlphaTest();                            // Oculus asks for the objects VERTEX_ALPHA and ALWAYS ("off"), not for equal ones
        if (alpha == null) b.append(" no-alpha");
        else b.append(' ').append(alpha.function()).append(' ').append(Float.floatToRawIntBits(alpha.reference())).append(alpha == AlphaTests.VERTEX_ALPHA ? " vertex-alpha" : alpha == AlphaTest.ALWAYS ? " off" : "");
        if (p instanceof GeometryInfoParameters g) b.append(g.hasGeometry ? " geometry" : "").append(g.hasTesselation ? " tesselation" : "");
        if (p instanceof VanillaParameters v) {
            b.append(v.isLines() ? " lines" : "").append(v.hasChunkOffset ? " chunk-offset" : "");
            inputs(b, v.inputs);
        } else if (p instanceof SodiumParameters s) {
            // SodiumTransformer alone reads this setting. Oculus changes it late in a pipeline's constructor, so a session's first world is patched with another value than the rest.
            b.append(WorldRenderingSettings.INSTANCE.shouldUseSeparateAo() ? " ao-apart" : " ao-in-color");
            inputs(b, s.inputs);
        }
        textures(b, textures, p.getTextureStage());
        return b.toString();
    }

    private static void inputs(StringBuilder b, ShaderAttributeInputs i) {
        if (i == null) {
            b.append(" no-inputs");
            return;
        }
        b.append(" inputs:").append(i.hasColor() ? 'c' : '-').append(i.hasTex() ? 't' : '-').append(i.hasOverlay() ? 'o' : '-').append(i.hasLight() ? 'l' : '-')
                .append(i.hasNormal() ? 'n' : '-').append(i.isNewLines() ? 'w' : '-').append(i.isGlint() ? 'g' : '-').append(i.isText() ? 'x' : '-');
    }

    /**
     * The names of custom textures to replace. TextureTransformer goes through the map in its own order, which differs between two starts of the game (enums without a fixed
     * hash are part of the key). The order can only matter when a new name in this stage is another's old name; then it goes into the key as it is, otherwise the entries are
     * sorted. (A name that is there twice, for two kinds of sampler, is no such case: only the entry of the declared kind is used.)
     */
    private static void textures(StringBuilder b, Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures, TextureStage stage) {
        if (textures.isEmpty()) return;
        List<String> lines = new ArrayList<>();
        Set<String> from = new HashSet<>(), to = new HashSet<>();
        textures.forEach((k, name) -> {
            lines.add(k.first().length() + ":" + k.first() + ' ' + k.second() + ' ' + k.third() + ' ' + name.length() + ":" + name);
            if (k.third() != stage || k.first().equals(name)) return;
            from.add(k.first());
            to.add(name);
        });
        boolean ordered = !Collections.disjoint(from, to);
        if (!ordered) Collections.sort(lines);
        b.append(ordered ? " textures in order" : " textures");
        for (String l : lines) b.append('\n').append(l);
    }

    // ---- the preprocessor

    /** JcppProcessor.glslPreprocessSource. */
    public static String preprocessed(String source, Iterable<StringPair> defines, Supplier<String> stock) {
        if (!enabled || source == null || !(defines instanceof Collection)) return stock.get();      // anything else might be readable only once
        Ready r = ready();
        if (r.store == null || r.code.headsetInUse()) return stock.get();
        long t = System.nanoTime();
        TextStore.Key key = key(r.code, source, defines);
        byte[] kept = r.store.get(key);
        if (kept != null) {
            Texts found = unpack(kept, 1);
            if (found != null && found.text[0] != null) {
                if (VERIFY) {
                    String now = stock.get();
                    compare("preprocessed, from the file", now.equals(found.text[0]));
                    return now;
                }
                FILE.incrementAndGet();
                FILE_NANOS.addAndGet(System.nanoTime() - t);
                return found.text[0];
            }
        }
        String made = stock.get();
        COMPUTED.incrementAndGet();
        COMPUTED_NANOS.addAndGet(System.nanoTime() - t);
        if (made != null) r.store.put(key, pack(new Texts(1, new String[] {made})));
        return made;
    }

    // ---- keys

    private static TextStore.Key key(PatchCode code, Job job) {
        MessageDigest d = sha256();
        d.update(code.digest);
        d.update((byte) 'P');
        text(d, job.how);
        for (int i = 0; i < TYPES.length; i++) {
            String s = job.source(i);
            d.update((byte) (s == null ? 0 : 1));
            if (s != null) d.update(digest(s));
        }
        return TextStore.Key.of(d.digest());
    }

    private static TextStore.Key key(PatchCode code, String source, Iterable<StringPair> defines) {
        MessageDigest d = sha256();
        d.update(code.digest);
        d.update((byte) 'S');
        d.update(digest(defines));
        text(d, source);
        return TextStore.Key.of(d.digest());
    }

    /**
     * The definitions as the preprocessor knows them: it keeps them in a map by name, so the last value of a name counts and their order does not. The list itself has another
     * order every time the game starts (Oculus takes the biomes from a hash map of objects without a fixed hash). A shader pack's list is one object for hundreds of sources.
     */
    private static synchronized byte[] digest(Iterable<StringPair> defines) {
        if (defines == definesSeen) return definesDigest;
        TreeMap<String, String> last = new TreeMap<>();
        for (StringPair p : defines) last.put(p.key(), p.value());
        MessageDigest d = sha256();
        last.forEach((name, value) -> {
            text(d, name);
            text(d, value);
        });
        byte[] out = d.digest();
        if (defines instanceof ImmutableList) {
            definesSeen = defines;
            definesDigest = out;
        }
        return out;
    }

    /** Sources are asked for again and again as the same object (one source, several variants): each is digested once. */
    private static byte[] digest(String s) {
        synchronized (DIGESTS) {
            byte[] known = DIGESTS.get(s);
            if (known != null) return known;
        }
        MessageDigest d = sha256();
        text(d, s);
        byte[] out = d.digest();
        synchronized (DIGESTS) {
            DIGESTS.put(s, out);
        }
        return out;
    }

    private static void text(MessageDigest d, String s) {
        byte[] latin = latin(s);
        byte[] b = latin != null ? latin : wide(s);
        d.update(ByteBuffer.allocate(5).put((byte) (latin != null ? 1 : 2)).putInt(b.length).array());
        d.update(b);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- texts as bytes, exact for every string

    /** One byte per character, or null when that would lose one. */
    private static byte[] latin(String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        return b.length == s.length() && new String(b, StandardCharsets.ISO_8859_1).equals(s) ? b : null;
    }

    private static byte[] wide(String s) {
        byte[] b = new byte[2 * s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            b[2 * i] = (byte) (c >> 8);
            b[2 * i + 1] = (byte) c;
        }
        return b;
    }

    private static byte[] pack(Texts t) {
        byte[][] parts = new byte[t.text.length][];
        byte[] kind = new byte[t.text.length];
        int size = 1;
        for (int i = 0; i < t.text.length; i++) {
            if ((t.present >> i & 1) == 0) continue;
            size += 5;
            if (t.text[i] == null) continue;
            parts[i] = latin(t.text[i]);
            kind[i] = 1;
            if (parts[i] == null) {
                parts[i] = wide(t.text[i]);
                kind[i] = 2;
            }
            size += parts[i].length;
        }
        ByteBuffer b = ByteBuffer.allocate(size).put((byte) t.present);
        for (int i = 0; i < t.text.length; i++) {
            if ((t.present >> i & 1) == 0) continue;
            b.put(kind[i]).putInt(parts[i] == null ? 0 : parts[i].length);
            if (parts[i] != null) b.put(parts[i]);
        }
        return b.array();
    }

    /** Null when these bytes are not what pack wrote. */
    private static Texts unpack(byte[] raw, int kinds) {
        try {
            ByteBuffer b = ByteBuffer.wrap(raw);
            int present = b.get();
            if (present < 0 || present >> kinds != 0) return null;
            String[] text = new String[kinds];
            for (int i = 0; i < kinds; i++) {
                if ((present >> i & 1) == 0) continue;
                byte kind = b.get();
                int n = b.getInt(), at = b.position();
                if (kind < 0 || kind > 2 || n < 0 || n > b.remaining() || kind == 0 && n != 0) return null;
                if (kind == 1) {
                    text[i] = new String(raw, at, n, StandardCharsets.ISO_8859_1);
                } else if (kind == 2) {
                    char[] c = new char[n / 2];
                    for (int k = 0; k < c.length; k++) c[k] = (char) (raw[at + 2 * k] << 8 | raw[at + 2 * k + 1] & 0xFF);
                    text[i] = new String(c);
                }
                b.position(at + n);
            }
            return b.hasRemaining() ? null : new Texts(present, text);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- the file

    /** The first text (while the game loads the shader pack) reads the jars' digests and opens the file. */
    private static Ready ready() {
        Ready r = ready;
        if (r == null) {
            synchronized (ShaderTexts.class) {
                r = ready;
                if (r == null) ready = r = open();
            }
        }
        return r;
    }

    private static Ready open() {
        PatchCode code = PatchCode.read();
        if (code.digest == null) {
            LOGGER.info("Bons and Furious: {} stays off ({})", KEY, code.why);
            return new Ready(code, null);
        }
        TextStore store = null;
        try {
            Path file = file();
            if (file != null) store = TextStore.open(file, LIMIT);
        } catch (Exception | LinkageError e) {
            LOGGER.warn("Bons and Furious: {} keeps no file ({})", KEY, e.toString());
        }
        LOGGER.info("Bons and Furious: {} applies ({}){}", KEY, store == null ? "in memory only" : String.format(java.util.Locale.ROOT, "%d finished texts, %.1f MB%s", store.size(),
                store.bytes() / 1048576.0, store.readOnly() ? ", another game writes the file" : ""), VERIFY ? " - verification on" : "");
        return new Ready(code, store);
    }

    private static Path file() {
        String p = System.getProperty("bons_and_furious.shaderTexts.file");
        if (p != null) return p.isBlank() || p.equals("none") ? null : Path.of(p);
        return net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("bons_and_furious_cache").resolve("shader_texts.bin");
    }

    // ---- verification runs

    private static Map<PatchShaderType, String> checked(String where, Texts found, Map<?, ?> own, Supplier<Map<PatchShaderType, String>> stock) {
        own.clear();
        parsed = true;
        Map<PatchShaderType, String> now = stock.get();
        Map<PatchShaderType, String> kept = found.map();
        boolean same = now != null && now.getClass() == EnumMap.class && now.equals(kept);
        if (!same && now != null && now.keySet().equals(kept.keySet()) && kept.entrySet().stream().allMatch(e -> statements(e.getValue()).equals(statements(now.get(e.getKey()))))) {
            REORDERED.incrementAndGet();
            same = true;
        }
        compare("patched, " + where, same);
        return now;
    }

    /**
     * Two runs of Oculus can differ in one way: when a geometry or tesselation stage does not hand on what the next stage reads, it adds the missing declarations in the order of
     * a hash set of objects. The statements are the same then.
     */
    private static List<String> statements(String text) {
        List<String> out = new ArrayList<>();
        if (text != null) for (String s : text.split("[;\\n]")) if (!s.isBlank()) out.add(s.strip().replaceAll("\\s+", " "));
        Collections.sort(out);
        return out;
    }

    private static void compare(String what, boolean same) {
        long n = VERIFIED.incrementAndGet();
        if (!same) {
            long d = DIFFERENT.incrementAndGet();
            if (d <= 20) LOGGER.error("Bons and Furious: {} verify: a kept text ({}) is not what Oculus makes now (#{})", KEY, what, d);
        }
        if (n % 100 == 0) LOGGER.info("Bons and Furious: {} verify: {} kept texts compared, {} different, {} with declarations in another order", KEY, n, DIFFERENT.get(), REORDERED.get());
    }

    /** How many programs were answered or kept so far: it grows with every question while the switch is at work (ProgramsAhead asks for each program twice). */
    static long answers() {
        return MEMORY.get() + FILE.get() + COMPUTED.get() + VERIFIED.get();
    }

    /** Totals for a measurement; the proof also forgets everything between two "starts of the game" with this. */
    static String totals() {
        return String.format(java.util.Locale.ROOT, "%d from memory, %d from the file in %.1f ms, %d made in %.1f ms; %d compared, %d different, %d in another order", MEMORY.get(), FILE.get(), FILE_NANOS.get() / 1e6,
                COMPUTED.get(), COMPUTED_NANOS.get() / 1e6, VERIFIED.get(), DIFFERENT.get(), REORDERED.get());
    }

    static {
        if (Boolean.getBoolean("bons_and_furious.shaderTexts.metrics") || VERIFY)
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious: " + KEY + ": " + totals())));
    }

    /** Offline proof only: forget what this run knows and close the file, as if the game had been closed. */
    static void restart() throws Exception {
        Ready r = ready;
        if (r != null && r.store != null) {
            r.store.flush();
            r.store.close();
        }
        synchronized (PATCHED) {
            PATCHED.clear();
        }
        synchronized (DIGESTS) {
            DIGESTS.clear();
        }
        ready = null;
        definesSeen = null;
        for (AtomicLong a : Arrays.asList(MEMORY, FILE, COMPUTED, FILE_NANOS, COMPUTED_NANOS, VERIFIED, DIFFERENT, REORDERED)) a.set(0);
    }

    static TextStore store() {
        return ready().store;
    }
}
