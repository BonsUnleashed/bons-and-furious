package bons.furious.mixin.geckolib_shared_frames;

import bons.furious.patch.geckolib_shared_frames.FrameShare;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.object.BakedAnimations;

/**
 * geckolib_shared_keyframes: the table exists while GeckoLib reads its animation files. See FrameShare.
 *
 * Ported to 1.21.1: GeckoLib 4.9.3 drops the future of loadResources in this lambda, so the future of reload can be done
 * before the last animation file is read. The table therefore follows the future of loadResources itself.
 */
@Mixin(value = GeckoLibCache.class, remap = false)
public abstract class AnimationLoadMixin {
    @WrapOperation(method = "lambda$loadAnimations$3", at = @At(value = "INVOKE", target = "Lsoftware/bernie/geckolib/cache/GeckoLibCache;loadResources(Ljava/util/concurrent/Executor;Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/lang/String;Ljava/util/function/Function;Ljava/util/function/BiConsumer;)Ljava/util/concurrent/CompletableFuture;"))
    private static CompletableFuture<Void> bons$oneTable(Executor executor, ResourceManager resourceManager, String path,
            Function<ResourceLocation, BakedAnimations> loader, BiConsumer<ResourceLocation, BakedAnimations> map,
            Operation<CompletableFuture<Void>> original) {
        if (!FrameShare.ENABLED) return original.call(executor, resourceManager, path, loader, map);
        Object table = FrameShare.begin();
        CompletableFuture<Void> loading = original.call(executor, resourceManager, path, loader, map);
        loading.whenComplete((done, error) -> FrameShare.end(table));
        return loading;
    }
}
