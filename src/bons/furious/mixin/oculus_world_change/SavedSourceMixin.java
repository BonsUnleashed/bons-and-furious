package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ShaderTexts;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;
import org.spongepowered.asm.mixin.Mixin;

/** oculus_shader_text_saved: the preprocessor's one entry point asks {@link ShaderTexts} first. */
@Mixin(value = JcppProcessor.class, remap = false)
public abstract class SavedSourceMixin {
    @WrapMethod(method = "glslPreprocessSource(Ljava/lang/String;Ljava/lang/Iterable;)Ljava/lang/String;")
    private static String bons$savedSource(String source, Iterable<StringPair> environmentDefines, Operation<String> original) {
        return ShaderTexts.preprocessed(source, environmentDefines, () -> original.call(source, environmentDefines));
    }
}
