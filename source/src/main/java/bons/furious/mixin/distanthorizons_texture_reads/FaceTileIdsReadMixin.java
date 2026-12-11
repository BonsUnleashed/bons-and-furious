package bons.furious.mixin.distanthorizons_texture_reads;

import bons.furious.patch.distanthorizons_texture_reads.TextureRegistryReads;
import com.seibel.distanthorizons.core.dataObjects.render.textures.BlockTextureRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * distanthorizons_texture_registry_reads (Distant Horizons 3.3.3 for Minecraft 1.21.1, LGPL-3.0; client; ported from the Forge
 * switch for Distant Horizons 3.3.2): the one
 * BlockTextureRegistry.getFaceTileIds(setId) call of ColumnRenderBufferBuilder.makeLodRenderData (once per data point of a
 * section a LOD loader thread builds) reads the registry's published table instead of entering its monitor; an id the
 * table does not hold is asked of Distant Horizons' own method (TextureRegistryReads.faceTileIds). A @Redirect, because the
 * call runs tens of thousands of times per section. No Distant Horizons code is carried.
 */
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.ColumnRenderBufferBuilder", remap = false)
public abstract class FaceTileIdsReadMixin {
    @Redirect(method = "makeLodRenderData", at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/dataObjects/render/textures/BlockTextureRegistry;getFaceTileIds(I)[S"))
    private static short[] bons$faceTileIds(BlockTextureRegistry registry, int setId) {
        return TextureRegistryReads.faceTileIds(registry, setId);
    }
}
