package bons.furious.patch.oculus_world_change;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTests;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.OptionalBoolean;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.TransformPatcher;
import net.irisshaders.iris.shaderpack.loading.ProgramArrayId;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.texture.TextureStage;

/**
 * The shader programs a world's pipeline is about to make, in the form in which the driver will get them (for {@link ProgramsAhead}).
 *
 * <p>Iris 1.8.12 makes them in five ways, each with its own attribute places. The texts come from Iris' own patcher, asked with the
 * same arguments. Left out are the few programs whose text does not come from the pack. The list only decides what is prepared: a
 * program that is missing here, or that Iris asks for in another form, is compiled by the driver when Iris asks for it, as always.
 *
 * <p>Ported to 1.21.1: passes are asked for by ProgramArrayId and may come without a list of computes; a drawing program knows whether it
 * is Immersive Engineering's; the terrain's six programs come from SodiumPrograms (Oculus: SodiumTerrainPipeline and Embeddium's shader
 * override), whether the world has shadows or not.
 */
final class ProgramList {
    static final int VERTEX = 0x8B31, FRAGMENT = 0x8B30, GEOMETRY = 0x8DD9, CONTROL = 0x8E88, EVALUATION = 0x8E87, COMPUTE = 0x91B9;

    /** One program to list: how long its sources are, and the work that makes its final texts. */
    record Step(int weight, Supplier<ProgramsAhead.Program> make) {}

    /** ProgramCreator.create: every pass over the whole picture and every compute program. */
    private static final String[] PASS_NAMES = {"iris_Entity", "mc_Entity", "mc_midTexCoord", "at_tangent", "at_midBlock", "Position", "UV0"};
    private static final int[] PASS_PLACES = {11, 11, 12, 13, 14, 0, 1};
    /** SodiumPrograms.buildProgram: the terrain. */
    private static final String[] TERRAIN_NAMES = {"a_Position", "a_Color", "a_TexCoord", "a_LightAndData", "mc_Entity", "mc_midTexCoord", "at_tangent", "iris_Normal", "at_midBlock"};
    private static final int[] TERRAIN_PLACES = {0, 1, 2, 3, 11, 12, 13, 10, 14};
    /** SodiumPrograms.Pass: the program of the pack for each part of the terrain, first the shadows', then the world's. */
    private static final ProgramId[] TERRAIN = {ProgramId.ShadowSolid, ProgramId.ShadowCutout, ProgramId.ShadowWater, ProgramId.TerrainSolid, ProgramId.TerrainCutout, ProgramId.Water};
    /** IrisLodRenderProgram and IrisGenericRenderProgram: Distant Horizons. */
    private static final String[] DISTANT_NAMES = {"vPosition", "iris_color", "irisExtra"}, DISTANT_GENERIC_NAMES = {"vPosition"};
    private static final int[] DISTANT_PLACES = {0, 1, 2}, DISTANT_GENERIC_PLACES = {0};
    /** MixinShaderInstance: these attributes of a drawing program get the prefix iris_. */
    private static final Set<String> PREFIXED = Set.of("Position", "Color", "Normal", "UV0", "UV1", "UV2");

    private final List<Step> steps = new ArrayList<>();
    private final Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures;

    private ProgramList(Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures) {
        this.textures = textures;
    }

    /** The programs of one world, the longest first. */
    static List<Step> of(ProgramSet set, ProgramFallbackResolver resolver, Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures, boolean distantHorizons) {
        ProgramList l = new ProgramList(textures);
        l.computes(TextureStage.GBUFFERS_AND_SHADOW, set.getShadowCompute());
        l.passes(TextureStage.BEGIN, set, ProgramArrayId.Begin);
        l.passes(TextureStage.PREPARE, set, ProgramArrayId.Prepare);
        l.passes(TextureStage.DEFERRED, set, ProgramArrayId.Deferred);
        l.passes(TextureStage.COMPOSITE_AND_FINAL, set, ProgramArrayId.Composite);
        set.get(ProgramId.Final).ifPresent(s -> {
            l.pass(TextureStage.COMPOSITE_AND_FINAL, s);
            l.computes(TextureStage.COMPOSITE_AND_FINAL, set.getFinalCompute());
        });
        if (distantHorizons) l.distant(resolver, set.getPackDirectives().getShadowDirectives().isDhShadowEnabled().orElse(true));
        // whether the world gets shadow maps shows only while Iris works; a pack that has a shadow program and does not forbid shadows normally does
        boolean shadows = resolver.resolveNullable(ProgramId.ShadowSolid) != null && set.getPackDirectives().getShadowDirectives().isShadowEnabled() != OptionalBoolean.FALSE;
        l.drawing(resolver, shadows);
        if (shadows) l.passes(TextureStage.SHADOWCOMP, set, ProgramArrayId.ShadowComposite);
        for (ProgramId part : TERRAIN) l.terrain(resolver.resolveNullable(part), part == ProgramId.TerrainCutout || part == ProgramId.ShadowCutout);
        l.computes(TextureStage.SETUP, set.getSetup());
        l.steps.sort(Comparator.comparingInt(Step::weight).reversed());
        return l.steps;
    }

    private void add(Step s) {
        steps.add(s);
    }

    // ---- passes: CompositeRenderer, FinalPassRenderer, ShadowCompositeRenderer, IrisRenderingPipeline's computes

    private void passes(TextureStage stage, ProgramSet set, ProgramArrayId kind) {
        ProgramSource[] sources = set.getComposite(kind);
        ComputeSource[][] computes = set.getCompute(kind);             // empty when no pass has any
        for (int i = 0; i < sources.length; i++) {
            if (sources[i] != null && sources[i].isValid()) pass(stage, sources[i]);
            if (i < computes.length && computes[i] != null) computes(stage, computes[i]);
        }
    }

    private void pass(TextureStage stage, ProgramSource s) {
        add(new Step(length(s), () -> program(s.getName(), TransformPatcher.patchComposite(s.getName(), s.getVertexSource().orElseThrow(), s.getGeometrySource().orElse(null),
                s.getFragmentSource().orElseThrow(), stage, textures), PASS_NAMES, PASS_PLACES, VERTEX, GEOMETRY, FRAGMENT)));
    }

    private void computes(TextureStage stage, ComputeSource[] sources) {
        for (ComputeSource s : sources) {
            if (s == null || s.getSource().isEmpty()) continue;
            String source = s.getSource().get();
            add(new Step(source.length(), () -> {
                String made = TransformPatcher.patchCompute(s.getName(), source, stage, textures);
                return made == null ? null : new ProgramsAhead.Program(s.getName(), new int[] {COMPUTE}, new String[] {made}, PASS_NAMES, PASS_PLACES);
            }));
        }
    }

    // ---- everything the game draws itself: ShaderMap, ShaderCreator.create, ExtendedShader

    private void drawing(ProgramFallbackResolver resolver, boolean shadows) {
        for (ShaderKey key : ShaderKey.values()) {
            if (key.isShadow() && !shadows) continue;
            ProgramSource s = resolver.resolveNullable(key.getProgram());
            if (s == null || !s.isValid()) continue;                    // Iris writes a small program of its own then
            add(new Step(length(s), () -> {
                boolean lines = key.getProgram() == ProgramId.Line && resolver.has(ProgramId.Line);
                AlphaTest alpha = s.getDirectives().getAlphaTestOverride().orElse(key.getAlphaTest());
                ShaderAttributeInputs inputs = new ShaderAttributeInputs(key.getVertexFormat(), key.shouldIgnoreLightmap(), lines, !key.isShadow() && key.isGlint(), key.isText(),
                        key == ShaderKey.IE_COMPAT || key == ShaderKey.IE_COMPAT_SHADOW);
                Map<PatchShaderType, String> made = TransformPatcher.patchVanilla(key.getName(), s.getVertexSource().orElseThrow(), s.getGeometrySource().orElse(null),
                        s.getTessControlSource().orElse(null), s.getTessEvalSource().orElse(null), s.getFragmentSource().orElseThrow(), alpha, lines, true, inputs, textures);
                Collection<String> format = key.getVertexFormat().getElementAttributeNames();
                String[] names = new String[format.size()];
                int[] places = new int[names.length];
                int i = 0;
                for (String n : format) {
                    names[i] = PREFIXED.contains(n) ? "iris_" + n : n;
                    places[i] = i++;
                }
                return program(key.getName(), made, names, places, FRAGMENT, VERTEX, GEOMETRY, CONTROL, EVALUATION);
            }));
        }
    }

    // ---- the terrain: SodiumPrograms (made near the end of the pipeline's constructor)

    private void terrain(ProgramSource s, boolean cutout) {
        if (s == null) return;                                         // Iris makes none either
        add(new Step(length(s), () -> {
            AlphaTest alpha = s.getDirectives().getAlphaTestOverride().orElse(cutout ? AlphaTests.ONE_TENTH_ALPHA : AlphaTest.ALWAYS);
            return program(s.getName() + " (terrain)", TransformPatcher.patchSodium(s.getName(), s.getVertexSource().orElse(null), s.getGeometrySource().orElse(null),
                    s.getTessControlSource().orElse(null), s.getTessEvalSource().orElse(null), s.getFragmentSource().orElse(null), alpha, textures),
                    TERRAIN_NAMES, TERRAIN_PLACES, VERTEX, GEOMETRY, CONTROL, EVALUATION, FRAGMENT);
        }));
    }

    // ---- Distant Horizons: DHCompatInternal, IrisLodRenderProgram, IrisGenericRenderProgram

    private void distant(ProgramFallbackResolver resolver, boolean shadows) {
        ProgramSource terrain = resolver.resolveNullable(ProgramId.DhTerrain), water = resolver.resolveNullable(ProgramId.DhWater), generic = resolver.resolveNullable(ProgramId.DhGeneric),
                shadow = resolver.resolveNullable(ProgramId.DhShadow);
        if (terrain == null) return;                                    // Iris leaves Distant Horizons alone, or fails
        distant(terrain);
        if (generic != null && generic.isValid()) {
            add(new Step(length(generic), () -> program(generic.getName() + " (distant)", TransformPatcher.patchDHGeneric(generic.getName(), generic.getVertexSource().orElseThrow(),
                    generic.getTessControlSource().orElse(null), generic.getTessEvalSource().orElse(null), generic.getGeometrySource().orElse(null), generic.getFragmentSource().orElseThrow(), textures),
                    DISTANT_GENERIC_NAMES, DISTANT_GENERIC_PLACES, VERTEX, CONTROL, EVALUATION, GEOMETRY, FRAGMENT)));
        }
        if (water != null) distant(water);
        if (shadow != null && shadows) distant(shadow);
    }

    private void distant(ProgramSource s) {
        if (!s.isValid()) return;
        add(new Step(length(s), () -> program(s.getName() + " (distant)", TransformPatcher.patchDHTerrain(s.getName(), s.getVertexSource().orElseThrow(), s.getTessControlSource().orElse(null),
                s.getTessEvalSource().orElse(null), s.getGeometrySource().orElse(null), s.getFragmentSource().orElseThrow(), textures), DISTANT_NAMES, DISTANT_PLACES,
                VERTEX, CONTROL, EVALUATION, GEOMETRY, FRAGMENT)));
    }

    // ----

    /** The finished texts in the order in which their shaders are attached; null without a vertex or a fragment shader. */
    private static ProgramsAhead.Program program(String name, Map<PatchShaderType, String> made, String[] names, int[] places, int... order) {
        if (made == null || made.get(PatchShaderType.VERTEX) == null || made.get(PatchShaderType.FRAGMENT) == null) return null;
        int n = 0;
        int[] kinds = new int[order.length];
        String[] texts = new String[order.length];
        for (int kind : order) {
            String text = made.get(switch (kind) {
                case VERTEX -> PatchShaderType.VERTEX;
                case FRAGMENT -> PatchShaderType.FRAGMENT;
                case GEOMETRY -> PatchShaderType.GEOMETRY;
                case CONTROL -> PatchShaderType.TESS_CONTROL;
                default -> PatchShaderType.TESS_EVAL;
            });
            if (text == null) continue;
            kinds[n] = kind;
            texts[n++] = text;
        }
        return new ProgramsAhead.Program(name, java.util.Arrays.copyOf(kinds, n), java.util.Arrays.copyOf(texts, n), names, places);
    }

    private static int length(ProgramSource s) {
        int n = 0;
        for (Optional<String> t : List.of(s.getVertexSource(), s.getGeometrySource(), s.getTessControlSource(), s.getTessEvalSource(), s.getFragmentSource())) n += t.map(String::length).orElse(0);
        return n;
    }
}
