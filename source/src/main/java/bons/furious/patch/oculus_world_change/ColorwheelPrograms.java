package bons.furious.patch.oculus_world_change;

import dev.djefrey.colorwheel.compile.ClrwlShaderKey;
import dev.djefrey.colorwheel.compile.core.ClrwlCompilationHarness;
import dev.djefrey.colorwheel.compile.core.ClrwlProgramLinker;
import dev.djefrey.colorwheel.compile.core.ClrwlShaderCache;
import dev.djefrey.colorwheel.compile.core.ClrwlShaderResult;
import dev.djefrey.colorwheel.compile.core.ClrwlShaderSources;
import dev.djefrey.colorwheel.gl.ClrwlGlShader;
import dev.djefrey.colorwheel.gl.ClrwlShaderType;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectCullingGroup;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectDraw;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.material.Transparency;
import dev.engine_room.flywheel.backend.compile.ContextShader;
import dev.engine_room.flywheel.backend.engine.MaterialRenderState;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch colorwheel_parallel_program_compile (Colorwheel 1.3.0 with Flywheel's indirect drawing; client, Windows, NVIDIA; since 1.1.4).
 * Idea: ours.
 *
 * What happens without it. Colorwheel draws Create's machines with the shader pack. Every kind of moving part needs a program of its own, and Colorwheel makes it in the middle of the
 * frame that shows such a part for the first time. The graphics driver needs two to three seconds for each one it has not had yet, one after the other: after a change of the shader pack
 * or of the driver a base stands still for 10 to 20 seconds, soon after you have joined.
 *
 * What the switch does. When Colorwheel lacks a program, the texts of all the programs it is going to lack in this pass are written first, by Colorwheel's own code, and those this driver has not
 * had are compiled side by side by {@link ProgramsAhead}'s helpers. Then Colorwheel makes its programs itself, as always, and the driver finds them. Which programs a pass needs follows from
 * the pieces that wait to be drawn in it. A piece that is missing from the list is compiled as before.
 *
 * It does nothing when there are no helpers (see {@link ProgramsAhead}), and with Flywheel's other way of drawing.
 *
 * Ported to 1.21.1: no logic change. Colorwheel 1.3.0 for NeoForge and Flywheel 1.0.6 compile, link and sort with the same code as on 1.20.1.
 *
 * -Dbons_and_furious.colorwheelPrograms=false switches it off; .verify=true compares every text Colorwheel gives to the driver with the one that was written before.
 */
public final class ColorwheelPrograms {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "colorwheel_parallel_program_compile";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.colorwheelPrograms", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.colorwheelPrograms.verify");

    /** ClrwlProgram.preLink. */
    private static final String[] NAMES = {"_flw_aPos", "_flw_aColor", "_flw_aTexCoord", "_flw_aLight", "_flw_aNormal", "_clrwl_aEntity", "_clrwl_aMidTexCoord", "_clrwl_aTangent", "_clrwl_aMidBlock", "_flw_aOverlay"};
    private static final int[] PLACES = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9};

    /** The pieces of one kind of instance ({@link ClrwlIndirectCullingGroup}). */
    public interface Pieces {
        /** Adds the program of every piece that is drawn in the same pass as this one. */
        void bons$programs(ClrwlShaderKey now, Set<ClrwlShaderKey> programs);
    }

    /**
     * What was written for one world. Colorwheel uses a shader again when another program asks for one of the same name, although its text would be another one: machine parts with and without holes share
     * a vertex shader, whichever came first. So the texts stay as long as Colorwheel's shaders do, in a cache of its own kind that never sees a shader of the driver.
     */
    private static final class World {
        final Set<ClrwlShaderKey> listed = new HashSet<>();
        final ClrwlShaderCache shaders = new ClrwlShaderCache();
        final List<String> texts = new ArrayList<>();
    }

    // the game's thread only
    private static Collection<ClrwlIndirectCullingGroup<?>> drawn;                                          // what the pass that runs draws
    private static final Map<Object, World> WORLDS = new WeakHashMap<>();                                    // Colorwheel's programs for one world -> what was written for them
    private static List<String> texts;                                                                      // where finished texts go; null: Colorwheel works for the game

    private ColorwheelPrograms() {}

    /** ClrwlIndirectDrawManager: a pass begins, or ends (null). */
    public static void pass(Collection<ClrwlIndirectCullingGroup<?>> groups) {
        drawn = groups;
    }

    /** ClrwlIndirectCullingGroup's pieces, as submitSolid, drawTranslucent and submitOit ask for their programs. */
    public static void programs(InstanceType<?> type, List<ClrwlIndirectDraw> pieces, ClrwlShaderKey now, Set<ClrwlShaderKey> programs) {
        for (int i = 0, last = pieces.size() - 1; i <= last; i++) {
            ClrwlIndirectDraw d = pieces.get(i);
            if (pass(d.material().transparency()) != pass(now.transparency())) continue;
            if (i < last && together(d, pieces.get(i + 1))) continue;
            programs.add(ClrwlShaderKey.fromMaterial(type, d.material(), d.isEmbedded() ? ContextShader.EMBEDDED : ContextShader.DEFAULT, now.isShadow(), now.oit()));
        }
    }

    /** ClrwlIndirectCullingGroup.sortDraws: neighbours like these are drawn at once, with the program of the last one. */
    private static boolean together(ClrwlIndirectDraw a, ClrwlIndirectDraw b) {
        return a.isEmbedded() == b.isEmbedded() && MaterialRenderState.materialEquals(a.material(), b.material());
    }

    /** ClrwlIndirectCullingGroup.sortDraws: these three are drawn apart from each other. */
    private static int pass(Transparency t) {
        return t == Transparency.TRANSLUCENT ? 1 : t == Transparency.ORDER_INDEPENDENT ? 2 : 0;
    }

    /** ClrwlCompilationHarness.compile, for a program Colorwheel does not have yet. The map may only be read here. */
    @SuppressWarnings("unchecked")
    public static <K, P extends GlProgram> void before(Object owner, K key, ClrwlShaderSources sources, ClrwlCompilationHarness.KeyCompiler<K, P> compiler, Map<K, P> made) {
        if (!enabled || texts != null || drawn == null || !(key instanceof ClrwlShaderKey now) || now.context() == ContextShader.CRUMBLING) return;
        try {
            World world = WORLDS.computeIfAbsent(owner, x -> new World());
            if (world.listed.contains(now) || !ProgramsAhead.ready(KEY)) return;
            Set<ClrwlShaderKey> wanted = new LinkedHashSet<>();
            wanted.add(now);
            for (ClrwlIndirectCullingGroup<?> g : drawn) ((Pieces) g).bons$programs(now, wanted);
            wanted.removeIf(k -> made.containsKey(k) || !world.listed.add(k));
            long t = System.nanoTime();
            List<ProgramsAhead.Program> list = write(world, wanted, sources, (ClrwlCompilationHarness.KeyCompiler<ClrwlShaderKey, GlProgram>) (Object) compiler);
            if (VERIFY) LOGGER.info("Bons and Furious: {} verify: {} of {} programs written in {} ms", KEY, list.size(), wanted.size(), (System.nanoTime() - t) / 1_000_000);
            ProgramsAhead.together(KEY, list);
        } catch (Throwable e) {                                                                             // whatever it is: Colorwheel goes on as it always did
            enabled = false;
            try {
                LOGGER.info("Bons and Furious: {} stays off ({})", KEY, e.toString());
            } catch (Throwable again) {
                // not even memory for this line; it is off all the same
            }
        }
    }

    /** What Colorwheel would give to the driver for these programs, written by Colorwheel. */
    private static List<ProgramsAhead.Program> write(World world, Collection<ClrwlShaderKey> wanted, ClrwlShaderSources sources, ClrwlCompilationHarness.KeyCompiler<ClrwlShaderKey, GlProgram> compiler) {
        List<ProgramsAhead.Program> list = new ArrayList<>();
        TextOnly end = new TextOnly();
        texts = world.texts;
        try {
            for (ClrwlShaderKey k : wanted) {
                try {
                    compiler.compile(k, sources, world.shaders, end);
                } catch (Written e) {
                    list.add(program(k, end.shaders));
                } catch (RuntimeException e) {
                    // a program Colorwheel cannot write: it meets the same fault in a moment and reports it
                }
            }
        } finally {
            texts = null;
        }
        return list;
    }

    private static ProgramsAhead.Program program(ClrwlShaderKey key, List<ClrwlGlShader> shaders) {
        int[] kinds = new int[shaders.size()];
        String[] all = new String[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            kinds[i] = shaders.get(i).type.glEnum;
            all[i] = texts.get(shaders.get(i).handle());
        }
        return new ProgramsAhead.Program(key.getPath(), kinds, all, NAMES, PLACES);
    }

    /** ClrwlCompilation.compile, with the finished text. Null: Colorwheel gives it to the driver; otherwise a shader that is only the number of its text. */
    public static ClrwlShaderResult text(StringBuilder text, ClrwlShaderType type, String name) {
        if (texts == null) {
            if (VERIFY) Verify.real(text, type, name);
            return null;
        }
        String t = text.toString();
        texts.add(t);
        if (VERIFY) Verify.WRITTEN.add(Verify.number(t));
        return ClrwlShaderResult.success(new ClrwlGlShader(texts.size() - 1, type, name), "");
    }

    /** Comes where Colorwheel would link: the program's shaders are written, more is not wanted. */
    private static final class TextOnly extends ClrwlProgramLinker<ClrwlShaderKey, GlProgram> {
        private static final Written WRITTEN = new Written();
        private List<ClrwlGlShader> shaders;

        TextOnly() {
            super((k, handle) -> null);
        }

        @Override
        public GlProgram link(ClrwlShaderKey key, List<ClrwlGlShader> shaders, Consumer<GlProgram> preLink) {
            this.shaders = shaders;
            throw WRITTEN;
        }
    }

    private static final class Written extends RuntimeException {
        Written() {
            super(null, null, false, false);
        }
    }

    /** Verification runs only. */
    private static final class Verify {
        private static final Set<Long> WRITTEN = new HashSet<>();                                            // hash and length of every text that was written
        private static int compared, different;

        static void real(StringBuilder text, ClrwlShaderType type, String name) {
            if (type == ClrwlShaderType.COMPUTE || drawn == null || !enabled || !ProgramsAhead.ready(KEY)) return;
            compared++;
            if (!WRITTEN.contains(number(text.toString()))) {
                different++;
                LOGGER.error("Bons and Furious: {} verify: the text of {}.{} DIFFERS from every text that was written before", KEY, name, type.extension);
            }
            LOGGER.info("Bons and Furious: {} verify: {} texts compared, {} different (last: {}.{})", KEY, compared, different, name, type.extension);
        }

        static long number(String t) {
            return (long) t.hashCode() << 32 | t.length();
        }
    }
}
