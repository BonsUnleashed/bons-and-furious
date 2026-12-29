package bons.furious.mixin.distanthorizons_frame;

import bons.furious.patch.distanthorizons_frame.FogColorOnce;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.common.wrappers.minecraft.MinecraftRenderWrapper_neoforge;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** distanthorizons_fog_color_once, part 1 of 2: getFogColor's FogRenderer.setupColor call goes through {@link FogColorOnce#setup}. */
@Mixin(value = MinecraftRenderWrapper_neoforge.class, remap = false)
public abstract class FogColorCallMixin {
    @WrapOperation(method = "getFogColor", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FogRenderer;setupColor(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)V"))
    private void bons$fogColorOnce(Camera camera, float partialTick, ClientLevel level, int distance, float darkness, Operation<Void> original) {
        FogColorOnce.setup(camera, partialTick, level, distance, darkness, original);
    }
}
