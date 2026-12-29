package bons.furious.mixin.geckolib_shared_frames;

import bons.furious.patch.geckolib_shared_frames.FrameShare;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import software.bernie.geckolib.cache.GeckoLibCache;

/** geckolib_shared_keyframes: the table exists while GeckoLib loads its files. See FrameShare. */
@Mixin(value = GeckoLibCache.class, remap = false)
public abstract class ReloadMixin {
    @WrapMethod(method = "reload")
    private static CompletableFuture<Void> bons$oneTable(PreparableReloadListener.PreparationBarrier stage, ResourceManager resourceManager,
            ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler, Executor backgroundExecutor, Executor gameExecutor,
            Operation<CompletableFuture<Void>> original) {
        if (!FrameShare.ENABLED) return original.call(stage, resourceManager, preparationsProfiler, reloadProfiler, backgroundExecutor, gameExecutor);
        Object table = FrameShare.begin();
        CompletableFuture<Void> loading = original.call(stage, resourceManager, preparationsProfiler, reloadProfiler, backgroundExecutor, gameExecutor);
        loading.whenComplete((done, error) -> FrameShare.end(table));
        return loading;
    }
}
