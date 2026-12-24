package bons.furious.mixin.alexscaves_carving;

import bons.furious.patch.alexscaves_carving.CaveBiomes;
import com.github.alexmodguy.alexscaves.server.level.structure.piece.AbstractCaveGenerationStructurePiece;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * alexscaves_cave_biome_writes_once (Alex's Caves 2.0.2): AbstractCaveGenerationStructurePiece.replaceBiomes goes down 8 blocks at a
 * time, so it meets every 16 block section twice in a row. The second time its section index reads as -1, which the original skips
 * ("no such section"); the first write stands (see CaveBiomes). Carries none of Alex's Caves' code.
 */
@Mixin(value = AbstractCaveGenerationStructurePiece.class, remap = false)
public abstract class CaveBiomeSectionsMixin {
    @ModifyExpressionValue(method = "replaceBiomes", require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;m_151564_(I)I"))
    private int bons$eachSectionOnce(int index, @Share("bons$lastSection") LocalIntRef last) {
        if (index < 0) return index;
        boolean repeat = last.get() == index + 1;      // 0 = none yet
        last.set(index + 1);
        if (CaveBiomes.METRICS) {
            CaveBiomes.SECTIONS.increment();
            if (repeat) CaveBiomes.REPEATED_SECTIONS.increment();
        }
        return repeat && CaveBiomes.ACTIVE ? -1 : index;
    }
}