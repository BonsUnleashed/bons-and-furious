package bons.furious.patch.oculus_entity_quad;

import bons.furious.guard.Guards;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * oculus_entity_quad_direct, checked once while BufferBuilder is transformed (EntityQuadPlugin.postApply, when every mod's
 * mixins are merged into the class): the switch leaves out the calls of the steps in SKIPPED, so another mod's code in one of
 * them would no longer run. The mixins in KNOWN were read (their hooks do nothing for an entity quad, or the switch does what
 * they do; the guard table holds their fingerprints). Any other mixin that replaced one of the steps, or whose injector can
 * name one of them, makes the switch stand down, as does a mixin whose class cannot be read.
 */
public final class QuadHooks {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    private static final String MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    /** The steps of an entity vertex the switch does not call: BufferBuilder's by SRG and readable name, then Oculus' own. */
    private static final Set<String> SKIPPED = Set.of("m_5752_", "endVertex", "m_5751_", "nextElement", "m_5832_", "putFloat", "m_5672_", "putByte",
            "m_5586_", "putShort", "m_6297_", "currentElement", "m_85665_", "ensureVertexCapacity", "m_5483_", "m_6122_", "color", "m_7421_", "uv",
            "m_7122_", "overlayCoords", "m_7120_", "uv2", "m_85793_", "uvShort", "m_5601_", "normal",
            "iris$beforeNext", "fillExtendedData", "putInt", "batchedentityrendering$onNext", "duplicateLastVertex", "injectEmission");
    private static final Set<String> KNOWN = Set.of(
            "net.irisshaders.iris.mixin.vertices.MixinBufferBuilder",
            "net.irisshaders.iris.mixin.vertices.block_rendering.MixinBufferBuilder_SeparateAo",
            "net.irisshaders.batchedentityrendering.mixin.MixinBufferBuilder",
            "net.irisshaders.batchedentityrendering.mixin.MixinBufferBuilder_SegmentRendering",
            "me.jellysquid.mods.sodium.mixin.core.render.immediate.consumer.BufferBuilderMixin",
            "me.jellysquid.mods.sodium.mixin.features.render.immediate.buffer_builder.BufferBuilderMixin",
            "me.jellysquid.mods.sodium.mixin.features.render.immediate.buffer_builder.intrinsics.BufferBuilderMixin",
            "me.jellysquid.mods.sodium.mixin.features.render.immediate.buffer_builder.sorting.BufferBuilderMixin",
            "dev.djefrey.colorwheel.mixin.mc.BufferBuilderMixin");

    /** Why the switch stands down, or null. Read once, when EntityQuads starts (after BufferBuilder is loaded). */
    static volatile String foreign;

    private QuadHooks() {
    }

    static void check(ClassNode target) {
        String why = null;
        try {
            Set<String> others = new LinkedHashSet<>();
            for (MethodNode m : target.methods) {
                String mixin = mergedBy(m);
                if (mixin == null || KNOWN.contains(mixin) || mixin.startsWith("bons.furious.")) continue;
                if (SKIPPED.contains(m.name)) why = mixin + " replaces " + m.name;
                others.add(mixin);
            }
            for (String mixin : others) {
                if (why != null) break;
                String step = hooked(Guards.mixinNode(mixin));
                if (step != null) why = mixin + " has a hook in " + step;
            }
        } catch (Throwable t) {
            why = "the other mods' hooks in BufferBuilder could not be read (" + t + ")";
        }
        foreign = why;
        if (why != null) LOGGER.info("Bons and Furious: oculus_entity_quad_direct steps aside: {}", why);
    }

    private static String mergedBy(MethodNode m) {
        if (m.visibleAnnotations != null)
            for (AnnotationNode a : m.visibleAnnotations)
                if (a.desc.equals(MERGED) && a.values != null)
                    for (int i = 0; i + 1 < a.values.size(); i += 2) if ("mixin".equals(a.values.get(i))) return String.valueOf(a.values.get(i + 1));
        return null;
    }

    /** The step an injector of the mixin can name (its "method" selectors, any injector annotation), or null. */
    private static String hooked(ClassNode mixin) {
        for (MethodNode h : mixin.methods) {
            for (List<AnnotationNode> list : java.util.Arrays.asList(h.visibleAnnotations, h.invisibleAnnotations)) {
                if (list == null) continue;
                for (AnnotationNode a : list) {
                    if (a.values == null || !a.desc.contains("/inject") && !a.desc.contains("mixinsquared")) continue;
                    for (int i = 0; i + 1 < a.values.size(); i += 2) {
                        if (!"method".equals(a.values.get(i)) && !"name".equals(a.values.get(i))) continue;
                        Object v = a.values.get(i + 1);
                        for (Object s : v instanceof List<?> l ? l : List.of(v)) {
                            String name = name(String.valueOf(s));
                            if (name == null || SKIPPED.contains(name)) return String.valueOf(s);
                        }
                    }
                }
            }
        }
        return null;
    }

    /** The method name of a Mixin selector ("name", "name(desc)", "Lowner;name(desc)"); null for a pattern (it can name anything). */
    private static String name(String selector) {
        if (selector.indexOf('*') >= 0 || selector.startsWith("/") || selector.startsWith("@")) return null;
        String s = selector;
        int semi = s.indexOf(';'), paren = s.indexOf('(');
        if (s.startsWith("L") && semi >= 0 && (paren < 0 || semi < paren)) s = s.substring(semi + 1);
        paren = s.indexOf('(');
        return paren >= 0 ? s.substring(0, paren) : s;
    }
}
