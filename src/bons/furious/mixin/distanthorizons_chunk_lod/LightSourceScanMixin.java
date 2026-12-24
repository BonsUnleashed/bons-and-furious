package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.LightSources;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_forge;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** distanthorizons_light_source_palette (Distant Horizons 3.3.2, LGPL-3.0; both sides). See {@link LightSources}. m_284254_ = ChunkAccess.findBlockLightSources. */
@Mixin(value = ChunkWrapper_forge.class, remap = false)
public abstract class LightSourceScanMixin {
    @WrapOperation(method = "getWorldBlockLightPosList", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;m_284254_(Ljava/util/function/BiConsumer;)V"))
    private void bonsAndFurious$findByKind(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out, Operation<Void> original) {
        LightSources.find(chunk, out, original);
    }
}
