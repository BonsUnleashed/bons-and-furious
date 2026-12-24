package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ParserMemory;
import io.github.douira.glsl_transformer.ast.transform.EnumASTTransformer;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.pipeline.transform.TransformPatcher;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** oculus_parser_memory_freed: {@link ParserMemory} gets to know the patcher's parser. */
@Mixin(value = TransformPatcher.class, remap = false)
public abstract class ParserLentMixin {
    @Shadow
    @Final
    private static EnumASTTransformer<Parameters, PatchShaderType> transformer;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void bons$parserReady(CallbackInfo ci) {
        ParserMemory.parser = transformer;
    }
}
