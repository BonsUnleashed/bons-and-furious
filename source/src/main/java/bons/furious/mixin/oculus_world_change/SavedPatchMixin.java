package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ShaderTexts;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.TransformPatcher;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** oculus_shader_text_saved: TransformPatcher's two private entry points ask {@link ShaderTexts} first. */
@Mixin(value = TransformPatcher.class, remap = false)
public abstract class SavedPatchMixin {
    @Shadow
    @Final
    private static Map<?, Map<PatchShaderType, String>> cache;

    @WrapMethod(method = "transform(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/pipeline/transform/parameter/Parameters;)Ljava/util/Map;")
    private static Map<PatchShaderType, String> bons$savedProgram(String name, String vertex, String geometry, String tessControl, String tessEval, String fragment, Parameters parameters,
            Operation<Map<PatchShaderType, String>> original) {
        return ShaderTexts.patched(new String[] {vertex, geometry, tessControl, tessEval, fragment, null}, parameters, cache,
                () -> original.call(name, vertex, geometry, tessControl, tessEval, fragment, parameters));
    }

    @WrapMethod(method = "transformCompute(Ljava/lang/String;Ljava/lang/String;Lnet/irisshaders/iris/pipeline/transform/parameter/Parameters;)Ljava/util/Map;")
    private static Map<PatchShaderType, String> bons$savedCompute(String name, String compute, Parameters parameters, Operation<Map<PatchShaderType, String>> original) {
        return ShaderTexts.patched(new String[] {null, null, null, null, null, compute}, parameters, cache, () -> original.call(name, compute, parameters));
    }
}
