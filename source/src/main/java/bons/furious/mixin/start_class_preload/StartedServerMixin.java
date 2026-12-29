package bons.furious.mixin.start_class_preload;

import bons.furious.start.StartPreload;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * start_class_preload (NeoForge 21.1.252): ServerLifecycleHooks.handleServerStarted is the end of a server's start. In singleplayer the
 * client's own start is over long before, and the call does nothing. The method runs unchanged.
 */
@Mixin(value = ServerLifecycleHooks.class, remap = false)
public abstract class StartedServerMixin {
    @Inject(method = "handleServerStarted", at = @At("RETURN"), remap = false, require = 0)
    private static void bons$startOver(MinecraftServer server, CallbackInfo ci) {
        StartPreload.started();
    }
}
