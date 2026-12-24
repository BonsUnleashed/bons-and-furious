package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.SectionNotes;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.generation.DhLightingEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** distanthorizons_section_update_changed_columns (Distant Horizons 3.3.2, LGPL-3.0; both sides): sky light is written into all columns here. See {@link SectionNotes}. */
@Mixin(value = DhLightingEngine.class, remap = false)
public abstract class SkyLightResetMixin {
    @Inject(method = "bakeDataSourceSkyLight", at = @At("HEAD"))
    private void bonsAndFurious$written(FullDataSourceV2 section, int light, CallbackInfo ci) {
        SectionNotes.forget(section);
    }
}
