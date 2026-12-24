package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.ChunkCopy;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dataObjects.transformers.LodDataBuilder;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** distanthorizons_chunk_update_snapshot (Distant Horizons 3.3.2, LGPL-3.0; both sides), the columns for the distant view. See {@link ChunkCopy}. */
@Mixin(value = LodDataBuilder.class, remap = false)
public abstract class ChunkCopyColumnsMixin {
    @Inject(method = "createFromChunk", at = @At("HEAD"), cancellable = true)
    private static void bonsAndFurious$fromCopy(ILevelWrapper level, IChunkWrapper chunk, CallbackInfoReturnable<FullDataSourceV2> cir) {
        FullDataSourceV2 columns = ChunkCopy.columns(level, chunk);
        if (columns != null) cir.setReturnValue(columns);
    }
}
