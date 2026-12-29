package bons.furious.mixin.embeddium_air_sections;

import bons.furious.patch.embeddium_air_sections.AirSections;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.embeddedt.embeddium.impl.world.WorldSlice;
import org.embeddedt.embeddium.impl.world.cloned.ChunkRenderContext;
import org.embeddedt.embeddium.impl.world.cloned.ClonedChunkSection;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * embeddium_air_section_fill (Embeddium 1.0.15, client): the unpackBlockData call in copySectionData is left out for an empty
 * section whose array already holds only air. See AirSections.
 */
@Mixin(value = WorldSlice.class, remap = false)
public abstract class WorldSliceAirMixin {
    @Shadow
    @Final
    private static BlockState EMPTY_BLOCK_STATE;

    @Shadow
    @Final
    private BlockState[][] blockArrays;

    /** One flag per block array: true while the array is known to hold only air. */
    @Unique
    private boolean[] bons$allAir;

    // the last two parameters are copySectionData's own arguments (a @Local here would cost one reference object per call)
    @WrapOperation(method = "copySectionData", at = @At(value = "INVOKE",
            target = "Lorg/embeddedt/embeddium/impl/world/WorldSlice;unpackBlockData([Lnet/minecraft/world/level/block/state/BlockState;Lorg/embeddedt/embeddium/impl/world/cloned/ChunkRenderContext;Lorg/embeddedt/embeddium/impl/world/cloned/ClonedChunkSection;)V"),
            require = 1, allow = 1)
    private void bons$keepAirArrays(WorldSlice self, BlockState[] array, ChunkRenderContext context, ClonedChunkSection section,
                                    Operation<Void> original, ChunkRenderContext copied, int sectionIndex) {
        if (!AirSections.ENABLED) {
            original.call(self, array, context, section);
            return;
        }
        boolean[] allAir = this.bons$allAir;
        if (allAir == null) this.bons$allAir = allAir = new boolean[this.blockArrays.length];
        boolean air = section.getBlockData() == null;
        if (air && allAir[sectionIndex]) {
            if (AirSections.METRICS) AirSections.kept(array, EMPTY_BLOCK_STATE);
            return;
        }
        allAir[sectionIndex] = false;
        original.call(self, array, context, section);
        allAir[sectionIndex] = air;
        if (AirSections.METRICS) AirSections.written(air);
    }
}
