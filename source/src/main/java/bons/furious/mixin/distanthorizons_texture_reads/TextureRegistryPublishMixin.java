package bons.furious.mixin.distanthorizons_texture_reads;

import bons.furious.patch.distanthorizons_texture_reads.FaceSetTable;
import bons.furious.patch.distanthorizons_texture_reads.PublishedTextureRegistry;
import java.util.ArrayList;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * distanthorizons_texture_registry_reads (Distant Horizons 3.3.3 for Minecraft 1.21.1, LGPL-3.0; client; ported from the Forge switch
 * for Distant Horizons 3.3.2, whose guarded methods have the same fingerprints): BlockTextureRegistry publishes its tile
 * count and its list of face sets for readers that do not take its monitor (see TextureRegistryReads). Every hook runs
 * inside the critical section of Distant Horizons that changed the list, after the change:
 * <ul>
 * <li>the constructor's end (the instance is not visible to another thread yet);</li>
 * <li>every return of getOrCreateTileId (a synchronized method: the monitor is still held), the only place a tile is added;</li>
 * <li>registerBlockState, right after its ArrayList.add inside synchronized (this), the only place a face set is added;</li>
 * <li>clear (a synchronized method), after both lists were reset and before it calls the texture provider.</li>
 * </ul>
 * These are all the places the two lists change in 3.3.2 and 3.3.3 (every method of the class that touches them is fingerprinted). No Distant Horizons
 * code is carried: our own logic only.
 */
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.textures.BlockTextureRegistry", remap = false)
public abstract class TextureRegistryPublishMixin implements PublishedTextureRegistry {
    @Shadow
    @Final
    private ArrayList<byte[]> tilePixelsById;

    @Shadow
    @Final
    private ArrayList<short[]> faceTileIdsBySetId;

    @Unique
    private volatile int bons$tileCount;

    @Unique
    private volatile FaceSetTable bons$faceSets;

    @Unique
    private void bons$publishAll() {
        this.bons$faceSets = FaceSetTable.copyOf(this.faceTileIdsBySetId);
        this.bons$tileCount = this.tilePixelsById.size();
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void bons$publishAtBirth(CallbackInfo ci) {
        bons$publishAll();
    }

    @Inject(method = "getOrCreateTileId", at = @At("RETURN"))
    private void bons$publishTileCount(CallbackInfoReturnable<Short> cir) {
        int n = this.tilePixelsById.size();
        if (n != this.bons$tileCount) this.bons$tileCount = n;
    }

    @Inject(method = "registerBlockState", at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;add(Ljava/lang/Object;)Z", shift = At.Shift.AFTER))
    private void bons$publishFaceSet(CallbackInfoReturnable<Short> cir) {
        this.bons$faceSets = this.bons$faceSets.after(this.faceTileIdsBySetId);
    }

    @Inject(method = "clear", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lcom/seibel/distanthorizons/core/dataObjects/render/textures/BlockTextureRegistry;firstTileIdPendingUpload:I"))
    private void bons$publishAfterClear(CallbackInfo ci) {
        bons$publishAll();
    }

    @Override
    public int bons$publishedTileCount() {
        return this.bons$tileCount;
    }

    @Override
    public short[] bons$publishedFaceTileIds(int setId) {
        FaceSetTable table = this.bons$faceSets;
        return table == null ? null : table.get(setId);
    }
}
