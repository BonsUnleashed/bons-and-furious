package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.SectionNotes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.api.enums.config.EDhApiWorldCompressionMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * distanthorizons_section_update_changed_columns (Distant Horizons 3.3.2, LGPL-3.0; both sides). See {@link SectionNotes}. The notes are made with the
 * first search of a section; until then nothing needs noting, because the first search looks at every column.
 */
@Mixin(value = FullDataSourceV2.class, remap = false)
public abstract class SectionUpdateMixin implements SectionNotes.Keeper {
    @Shadow @Final private static ThreadLocal<FullDataPointIdMap> DATA_MAP_FOR_REMAPPING_REF;
    @Unique private SectionNotes bonsAndFurious$notes;

    @Override
    public SectionNotes bonsAndFurious$notes() {
        return this.bonsAndFurious$notes;
    }

    @Override
    public void bonsAndFurious$keep(SectionNotes notes) {
        this.bonsAndFurious$notes = notes;
    }

    /** Every merge writes its columns' new numbers through this method, one column at a time. */
    @ModifyVariable(method = "remapDataColumn", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int bonsAndFurious$merged(int column) {
        if (this.bonsAndFurious$notes != null) this.bonsAndFurious$notes.write(column);
        return column;
    }

    @Inject(method = "setSingleColumn", at = @At("HEAD"))
    private void bonsAndFurious$set(LongArrayList points, int x, int z, EDhApiWorldGenerationStep step, EDhApiWorldCompressionMode mode, CallbackInfo ci) {
        if (this.bonsAndFurious$notes != null) SectionNotes.forget((FullDataSourceV2) (Object) this);
    }

    @Inject(method = "clearAllNonAdjData", at = @At("HEAD"))
    private void bonsAndFurious$cleared(EDhDirection direction, CallbackInfo ci) {
        SectionNotes.forget((FullDataSourceV2) (Object) this);
    }

    @WrapOperation(method = "updateFromDataSource", at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/dataObjects/transformers/FullDataOcclusionCuller;cullHiddenDatapointsInColumn(Lcom/seibel/distanthorizons/core/dataObjects/fullData/sources/FullDataSourceV2;II)V"))
    private void bonsAndFurious$search(FullDataSourceV2 section, int x, int z, Operation<Void> original) {
        SectionNotes.search(section, x, z, original);
    }

    @Inject(method = "updateFromDataSource", at = @At(value = "INVOKE", target = "Lcom/seibel/distanthorizons/core/dataObjects/fullData/sources/FullDataSourceV2;generateHashCode()V"))
    private void bonsAndFurious$searched(FullDataSourceV2 input, CallbackInfoReturnable<Boolean> cir) {
        SectionNotes.searched((FullDataSourceV2) (Object) this);
    }

    @Inject(method = "removeUnusedIdsAndRemap", at = @At("HEAD"), cancellable = true)
    private void bonsAndFurious$renumber(CallbackInfo ci) {
        if (SectionNotes.renumber((FullDataSourceV2) (Object) this, DATA_MAP_FOR_REMAPPING_REF)) ci.cancel();
    }
}
