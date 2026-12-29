package bons.furious.mixin.start_class_preload;

import bons.furious.start.StartPreload;
import java.util.concurrent.Executor;
import net.minecraftforge.client.loading.ClientModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * start_class_preload (Forge 47.4.28, client): while the switch works the mods are constructed on one thread (as with maxThreads = 1), and their
 * setup steps, which Forge runs on the threads of the resource reload, run one after another (bons.furious.start.InOrder says why).
 */
@Mixin(value = ClientModLoader.class, remap = false)
public abstract class SetupOrderClientMixin {
    @ModifyArg(method = "lambda$begin$1", index = 1, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraftforge/fml/ModLoader;gatherAndInitializeMods(Lnet/minecraftforge/fml/ModWorkManager$DrivenExecutor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Executor bons$construct(Executor forge) {
        return StartPreload.one(forge);
    }

    @ModifyVariable(method = "startModLoading", index = 1, argsOnly = true, remap = false, at = @At("HEAD"))
    private static Executor bons$setup(Executor reload) {
        return StartPreload.order(reload);
    }

    @ModifyVariable(method = "finishModLoading", index = 1, argsOnly = true, remap = false, at = @At("HEAD"))
    private static Executor bons$finish(Executor reload) {
        return StartPreload.order(reload);
    }
}
