package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.SavedSections;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.spongepowered.asm.mixin.Mixin;

/** distanthorizons_saved_lod_direct_read (Distant Horizons 3.3.2, LGPL-3.0; both sides). See {@link SavedSections}. */
@Mixin(value = FullDataSourceV2DTO.class, remap = false)
public abstract class SavedSectionMixin {
    @WrapMethod(method = "readBlobToDataSourceDataArrayV2")
    private static void bonsAndFurious$columns(ByteArrayList blob, LongArrayList[] out, EDhDirection direction, EDhApiDataCompressionMode mode, Operation<Void> original) {
        SavedSections.columns(blob, out, direction, mode, original);
    }

    @WrapMethod(method = "readBlobToDataMapping")
    private static void bonsAndFurious$entries(FullDataPointIdMap map, ByteArrayList blob, long pos, ILevelWrapper level, EDhApiDataCompressionMode mode, Operation<Void> original) throws InterruptedException {
        SavedSections.entries(map, blob, pos, level, mode, original);
    }
}
