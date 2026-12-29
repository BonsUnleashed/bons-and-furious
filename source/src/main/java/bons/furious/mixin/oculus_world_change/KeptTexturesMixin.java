package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.KeptTextures;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.irisshaders.iris.pipeline.CustomTextureManager;
import net.irisshaders.iris.shaderpack.texture.CustomTextureData;
import net.irisshaders.iris.targets.backed.NativeImageBackedCustomTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** oculus_custom_textures_kept: a pipeline's PNG textures come from {@link KeptTextures} and go back there. */
@Mixin(value = CustomTextureManager.class, remap = false)
public abstract class KeptTexturesMixin {
    @Shadow
    @Final
    private List<AbstractTexture> ownedTextures;

    @WrapOperation(method = "createCustomTexture", at = @At(value = "NEW",
            target = "(Lnet/irisshaders/iris/shaderpack/texture/CustomTextureData$PngData;)Lnet/irisshaders/iris/targets/backed/NativeImageBackedCustomTexture;"))
    private NativeImageBackedCustomTexture bons$keptTexture(CustomTextureData.PngData data, Operation<NativeImageBackedCustomTexture> original) {
        return KeptTextures.use(data, () -> original.call(data));
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void bons$giveBack(CallbackInfo ci) {
        this.ownedTextures.removeIf(KeptTextures::giveBack);
    }
}
