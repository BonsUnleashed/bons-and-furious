package bons.furious.mixin.distanthorizons_texture_reads;

import bons.furious.patch.distanthorizons_texture_reads.TextureRegistryReads;
import com.seibel.distanthorizons.core.dataObjects.render.textures.BlockTextureRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * distanthorizons_texture_registry_reads (Distant Horizons 3.3.3 for Minecraft 1.21.1, LGPL-3.0; client; ported from the Forge
 * switch for Distant Horizons 3.3.2): the BlockTextureRegistry.getTileCount()
 * call at the start of AbstractBlockTextureAtlas.uploadPendingTiles (the render thread, every Distant Horizons render pass)
 * reads the registry's published count instead of entering its monitor (TextureRegistryReads.tileCount). The rest of the
 * method, including getAndClearPendingUploadTiles when the count changed, is untouched. No Distant Horizons code is carried.
 */
@Mixin(targets = "com.seibel.distanthorizons.core.render.AbstractBlockTextureAtlas", remap = false)
public abstract class TileCountReadMixin {
    @Redirect(method = "uploadPendingTiles", at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/dataObjects/render/textures/BlockTextureRegistry;getTileCount()I"))
    private int bons$tileCount(BlockTextureRegistry registry) {
        return TextureRegistryReads.tileCount(registry);
    }
}
