package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ParserMemory;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** oculus_parser_memory_freed: with the pipeline in place, the shader parser forgets what it has read for it. */
@Mixin(value = PipelineManager.class, remap = false)
public abstract class ParserForgetsMixin {
    @ModifyReturnValue(method = "preparePipeline", at = @At("RETURN"))
    private WorldRenderingPipeline bons$parserForgets(WorldRenderingPipeline pipeline) {
        ParserMemory.pipelineStands();
        return pipeline;
    }
}
