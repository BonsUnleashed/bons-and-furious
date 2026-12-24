package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ColorwheelPrograms;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectCullingGroup;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectDrawManager;
import dev.engine_room.flywheel.api.instance.InstanceType;
import java.util.Map;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** colorwheel_parallel_program_compile: {@link ColorwheelPrograms} knows what the pass that runs is drawing. */
@Mixin(value = ClrwlIndirectDrawManager.class, remap = false)
public abstract class MachinePassMixin {
    @Shadow
    @Final
    private Map<InstanceType<?>, ClrwlIndirectCullingGroup<?>> cullingGroups;

    @Inject(method = {"renderSolid", "renderTranslucent"}, at = @At("HEAD"))
    private void bons$passBegins(IrisRenderingPipeline pipeline, boolean shadow, CallbackInfo ci) {
        ColorwheelPrograms.pass(cullingGroups.values());
    }

    @Inject(method = {"renderSolid", "renderTranslucent"}, at = @At("RETURN"))
    private void bons$passEnds(IrisRenderingPipeline pipeline, boolean shadow, CallbackInfo ci) {
        ColorwheelPrograms.pass(null);
    }
}
