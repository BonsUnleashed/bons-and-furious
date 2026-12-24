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
    @Shadow private static float f_109010_;
    @Shadow private static float f_109011_;
    @Shadow private static float f_109012_;

    @Inject(method = "m_109018_", at = @At("HEAD"))
    private static void bons$computing(Camera camera, float partialTick, ClientLevel level, int distance, float darkness, CallbackInfo ci) {
        FogColorOnce.computing();
    }

    @WrapOperation(method = "m_109018_", require = 0, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clearColor(FFFF)V"))
    private static void bons$clearColor(float red, float green, float blue, float alpha, Operation<Void> original) {
        FogColorOnce.clear(red, green, blue, alpha);
        original.call(red, green, blue, alpha);
    }

    @Inject(method = "m_109018_", at = @At("RETURN"))
    private static void bons$computed(Camera camera, float partialTick, ClientLevel level, int distance, float darkness, CallbackInfo ci) {
        FogColorOnce.result(f_109010_, f_109011_, f_109012_);
    }
}
