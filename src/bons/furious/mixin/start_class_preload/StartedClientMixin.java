package bons.furious.mixin.start_class_preload;

import bons.furious.start.StartPreload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Overlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * start_class_preload (Minecraft 1.20.1 on Forge 47.4.28, client): Minecraft.setOverlay(null) (m_91150_) is the moment the first
 * loading overlay goes away, the end of the start (the title screen itself is made long before). The method runs unchanged.
 * No guard row on purpose: a client class in the guard table would make the whole switch stand down on a dedicated server, and
 * without this hook the switch only ends by its time limit and records nothing.
 */
@Mixin(value = Minecraft.class, remap = false)
public abstract class StartedClientMixin {
    @Inject(method = "m_91150_", at = @At("HEAD"), require = 0)
    private void bons$startOver(Overlay overlay, CallbackInfo ci) {
        if (overlay == null) StartPreload.started();
    }
}
