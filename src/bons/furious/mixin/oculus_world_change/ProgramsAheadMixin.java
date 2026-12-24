package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ProgramsAhead;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.program.ComputeProgram;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** oculus_parallel_program_compile: {@link ProgramsAhead} comes before the constructor makes the first program out of the shader pack. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public abstract class ProgramsAheadMixin {
    @Shadow
    @Final
    private ProgramFallbackResolver resolver;
    @Shadow
    @Final
    private Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> customTextureMap;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;createShadowComputes([Lnet/irisshaders/iris/shaderpack/programs/ComputeSource;Lnet/irisshaders/iris/shaderpack/programs/ProgramSet;)[Lnet/irisshaders/iris/gl/program/ComputeProgram;"))
    private ComputeProgram[] bons$programsAhead(IrisRenderingPipeline self, ComputeSource[] compute, ProgramSet programs, Operation<ComputeProgram[]> original) {
        ProgramsAhead.before(programs, resolver, customTextureMap);
        return original.call(self, compute, programs);
    }
}
