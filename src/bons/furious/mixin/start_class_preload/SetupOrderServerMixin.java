package bons.furious.mixin.start_class_preload;

import bons.furious.start.StartPreload;
import java.util.concurrent.Executor;
import net.minecraftforge.server.loading.ServerModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * start_class_preload (Forge 47.4.28, dedicated server): as SetupOrderClientMixin, one thread for the three calls in ServerModLoader.load. A
 * client never loads this class.
 */
@Mixin(value = ServerModLoader.class, remap = false)
public abstract class SetupOrderServerMixin {
    @ModifyArg(method = "load", index = 1, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/ModLoader;gatherAndInitializeMods(Lnet/minecraftforge/fml/ModWorkManager$DrivenExecutor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Executor bons$construct(Executor forge) {
        return StartPreload.one(forge);
    }

    @ModifyArg(method = "load", index = 1, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/ModLoader;loadMods(Lnet/minecraftforge/fml/ModWorkManager$DrivenExecutor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Executor bons$setup(Executor forge) {
        return StartPreload.one(forge);
    }

    @ModifyArg(method = "load", index = 1, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/ModLoader;finishMods(Lnet/minecraftforge/fml/ModWorkManager$DrivenExecutor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Executor bons$finish(Executor forge) {
        return StartPreload.one(forge);
    }
}
