package bons.furious.mixin.distanthorizons_frame;

import bons.furious.patch.distanthorizons_frame.FogColorOnce;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** distanthorizons_fog_color_once, part 2 of 2: notes every FogRenderer.setupColor call and what it leaves behind. */
@Mixin(value = FogRenderer.class, remap = false)
public abstract class FogColorWatchMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(method = "setupColor", at = @At("HEAD"))
    private static void bons$computing(Camera camera, float partialTick, ClientLevel level, int distance, float darkness, CallbackInfo ci) {
        FogColorOnce.computing();
    }

    @WrapOperation(method = "setupColor", require = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearColor(FFFF)V"))
    private static void bons$clearColor(float red, float green, float blue, float alpha, Operation<Void> original) {
        FogColorOnce.clear(red, green, blue, alpha);
        original.call(red, green, blue, alpha);
    }

    @Inject(method = "setupColor", at = @At("RETURN"))
    private static void bons$computed(Camera camera, float partialTick, ClientLevel level, int distance, float darkness, CallbackInfo ci) {
        FogColorOnce.result(fogRed, fogGreen, fogBlue);
    }
}
