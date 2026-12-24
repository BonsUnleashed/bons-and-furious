package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.ChunkCopy;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.core.api.internal.chunkUpdating.ChunkUpdateQueueManager;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** distanthorizons_chunk_update_snapshot (Distant Horizons 3.3.2, LGPL-3.0; both sides), the two steps of the queue. See {@link ChunkCopy}. */
@Mixin(value = ChunkUpdateQueueManager.class, remap = false)
public abstract class ChunkCopyQueueMixin {
    @Inject(method = {"processQueuedChunkPreUpdate", "processChunkUpdate"}, at = {@At("HEAD"), @At("RETURN")}, require = 4)
    private void bonsAndFurious$newStep(CallbackInfo ci) {
        ChunkCopy.newStep();
    }

    @WrapOperation(method = "processQueuedChunkPreUpdate", at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/wrapperInterfaces/chunk/IChunkWrapper;createDhHeightMaps()V"))
    private void bonsAndFurious$heightMaps(IChunkWrapper chunk, Operation<Void> original) {
        ChunkCopy.heightMaps(chunk, original);
    }

    @WrapOperation(method = {"processQueuedChunkPreUpdate", "processChunkUpdate"}, require = 2, at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/wrapperInterfaces/chunk/IChunkWrapper;getBlockBiomeHashCode()I"))
    private int bonsAndFurious$hash(IChunkWrapper chunk, Operation<Integer> original) {
        return ChunkCopy.hash(chunk, original);
    }
}
