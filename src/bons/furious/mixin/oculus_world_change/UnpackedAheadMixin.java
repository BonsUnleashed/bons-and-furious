package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.KeptTextures;
import com.mojang.blaze3d.platform.NativeImage;
import net.irisshaders.iris.targets.backed.NativeImageBackedCustomTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** oculus_custom_textures_kept: a new texture takes the picture that was unpacked in the background, if there is one. */
@Mixin(value = NativeImageBackedCustomTexture.class, remap = false)
public abstract class UnpackedAheadMixin {
    @Inject(method = "create([B)Lcom/mojang/blaze3d/platform/NativeImage;", at = @At("HEAD"), cancellable = true)
    private static void bons$unpackedAhead(byte[] content, CallbackInfoReturnable<NativeImage> cir) {
        NativeImage picture = KeptTextures.unpackedAhead(content);
        if (picture != null) cir.setReturnValue(picture);
    }
}
