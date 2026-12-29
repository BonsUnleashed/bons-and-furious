package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.KeptTextures;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** oculus_custom_textures_kept: with the next pipeline in place, textures no pipeline uses are released. */
@Mixin(value = PipelineManager.class, remap = false)
public abstract class PipelineStandsMixin {
    @ModifyReturnValue(method = "preparePipeline", at = @At("RETURN"))
    private WorldRenderingPipeline bons$pipelineStands(WorldRenderingPipeline pipeline) {
        KeptTextures.pipelineStands();
        return pipeline;
    }
}
