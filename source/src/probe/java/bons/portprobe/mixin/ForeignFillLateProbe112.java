package bons.portprobe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Development-only (never shipped), 1.1.2+mc1.21.1 port: stands in for another mod that changes Embeddium's
 * DefaultChunkRenderer.fillCommandBuffer with a MixinExtras injector (as Chunks Fade In 3.0.27 does on Forge), so the qualification
 * runs bug sweep 6's F69 path: MixinExtras applies its injectors after every config plugin's postApply, so the untouched probe's
 * fingerprint still sees the shipped method, and only Guards.lateForeign (the foreign mixins merged into the class, read for
 * MixinExtras annotations naming the method) makes the batch cache stand down. A @WrapOperation around the fill's
 * MultiDrawBatch.clear() call that only calls it. Applied only with -Dbons_and_furious.foreignFillLate112=true (ProbeMixinPlugin).
 */
@Mixin(targets = "org.embeddedt.embeddium.impl.render.chunk.DefaultChunkRenderer", remap = false)
public abstract class ForeignFillLateProbe112 {
    @WrapOperation(method = "fillCommandBuffer", at = @At(value = "INVOKE", target = "Lorg/embeddedt/embeddium/impl/gl/device/MultiDrawBatch;clear()V"),
            require = 0)
    private static void bons$probeFillLate(MultiDrawBatch batch, Operation<Void> original) {
        original.call(batch);
    }
}
