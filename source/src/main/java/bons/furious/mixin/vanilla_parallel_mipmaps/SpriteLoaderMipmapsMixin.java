package bons.furious.mixin.vanilla_parallel_mipmaps;

import bons.furious.patch.vanilla_parallel_mipmaps.ParallelMipmaps;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_parallel_mipmaps (Minecraft 1.21.1 with NeoForge 21.1.252, client only): SpriteLoader.stitch, the one
 * CompletableFuture.runAsync call that makes the mip levels of every sprite of the atlas in one task. ParallelMipmaps shares that
 * task between the workers of the same pool. The two locals are the ones the task captures: the atlas's sprites and the mip level
 * (the seventh int of the method, after the asked level, the atlas limit and four sizes; the guards fingerprint the method).
 * lambda$stitch$1 is the body of Minecraft's loop, called once per sprite. What other mods change in the method's sprite list happens
 * before this call.
 */
@Mixin(value = SpriteLoader.class, remap = false)
public abstract class SpriteLoaderMipmapsMixin {
    @Shadow
    private static void lambda$stitch$1(int level, TextureAtlasSprite sprite) {
        throw new AssertionError();
    }

    @WrapOperation(method = "stitch", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> bons$sharedMipmaps(Runnable loop, Executor executor, Operation<CompletableFuture<Void>> original,
                                                       @Local Map<ResourceLocation, TextureAtlasSprite> sprites, @Local(ordinal = 6) int level) {
        return ParallelMipmaps.run(loop, executor, sprites, level, sprite -> lambda$stitch$1(level, sprite), original);
    }
}
