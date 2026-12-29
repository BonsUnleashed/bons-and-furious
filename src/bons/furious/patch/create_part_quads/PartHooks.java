package bons.furious.patch.create_part_quads;

import bons.furious.guard.StepHooks;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;

/**
 * create_moving_parts_direct leaves out the calls of these steps. Checked once while BufferBuilder and Create's part class are
 * put together: the mixins in KNOWN were read (PartQuads does what they do, or leaves the buffer alone). Any other mod's mixin
 * that replaces one of the steps, or whose injector can name one, makes the switch stand aside (StepHooks).
 */
final class PartHooks {
    /** BufferBuilder's steps by SRG and readable name (the last three are default methods of VertexConsumer that a mixin could add), then Oculus' and Colorwheel's own. */
    private static final Set<String> SKIPPED = Set.of("m_5954_", "vertex", "m_5752_", "endVertex", "m_5751_", "nextElement", "m_5832_", "putFloat", "m_5672_", "putByte",
            "m_5586_", "putShort", "m_6297_", "currentElement", "m_85665_", "ensureVertexCapacity", "m_5483_", "m_6122_", "color", "m_7421_", "uv",
            "m_7122_", "overlayCoords", "m_7120_", "uv2", "m_85793_", "uvShort", "m_5601_", "normal", "m_85950_", "m_86008_", "m_85969_",
            "iris$beforeNext", "fillExtendedData", "putInt", "batchedentityrendering$onNext", "duplicateLastVertex", "injectEmission");
    /** Create's own loop and the light it asks for. */
    private static final Set<String> LOOP = Set.of("renderInto", "getLight", "lambda$getLight$3");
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

    /** Why the switch stands aside, or null; one for each of the two classes. */
    static volatile String buffer = "BufferBuilder was not checked", part = "Create's part class was not checked";

    private PartHooks() {
    }

    static void checkBuffer(ClassNode target) {
        buffer = StepHooks.find(target, SKIPPED, KNOWN);
    }

    static void checkPart(ClassNode target) {
        part = StepHooks.find(target, LOOP, KNOWN);
    }

    static String foreign() {
        return buffer != null ? buffer : part;
    }
}
