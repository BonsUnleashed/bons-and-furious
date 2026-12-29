package bons.furious.mixin.start_class_preload;

import bons.furious.start.StartPreload;
import java.util.concurrent.Executor;
import net.neoforged.neoforge.internal.CommonModLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * start_class_preload (NeoForge 21.1.252, both sides): while the switch works the mods are constructed on one thread (as with maxThreads = 1),
 * and their setup steps run one after another (bons.furious.start.InOrder says why): on a client NeoForge runs those on the threads
 * of the resource reload, on a dedicated server on its own pool.
 *
 * Ported to 1.21.1: ClientModLoader and ServerModLoader share the three steps begin, load and finish of CommonModLoader, so one mixin
 * replaces the two of the Forge version. The second Executor of load and finish is the one for the steps of the mods; the first,
 * for the tasks that need the main thread, stays as it is.
 */
@Mixin(value = CommonModLoader.class, remap = false)
public abstract class SetupOrderMixin {
    @ModifyArg(method = "begin", index = 1, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/neoforged/fml/ModLoader;gatherAndInitializeMods(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;Ljava/lang/Runnable;)V"))
    private static Executor bons$construct(Executor pool) {
        return StartPreload.one(pool);
    }

    @ModifyVariable(method = "load", index = 1, argsOnly = true, remap = false, at = @At("HEAD"))
    private static Executor bons$setup(Executor executor) {
        return StartPreload.order(executor);
    }

    @ModifyVariable(method = "finish", index = 1, argsOnly = true, remap = false, at = @At("HEAD"))
    private static Executor bons$finish(Executor executor) {
        return StartPreload.order(executor);
    }
}
