package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.BlockLightReach;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.core.api.internal.chunkUpdating.ChunkUpdateQueueManager;
import com.seibel.distanthorizons.core.generation.DhLightingEngine;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper;
import java.util.ArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** distanthorizons_block_light_reach (Distant Horizons 3.3.2, LGPL-3.0; both sides). See {@link BlockLightReach}. */
@Mixin(value = ChunkUpdateQueueManager.class, remap = false)
public abstract class BlockLightReachMixin {
    @WrapOperation(method = "processChunkUpdate", at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/generation/DhLightingEngine;bakeChunkBlockLighting(Lcom/seibel/distanthorizons/core/wrapperInterfaces/chunk/IChunkWrapper;Ljava/util/ArrayList;I)V"))
    private void bonsAndFurious$onlyLightThatArrives(DhLightingEngine engine, IChunkWrapper center, ArrayList<IChunkWrapper> near, int sky, Operation<Void> original) {
        BlockLightReach.bake(engine, center, near, sky, original);
    }
}
