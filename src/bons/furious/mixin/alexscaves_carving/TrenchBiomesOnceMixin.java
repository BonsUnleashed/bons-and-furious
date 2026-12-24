package bons.furious.mixin.alexscaves_carving;

import bons.furious.patch.alexscaves_carving.CaveBiomes;
import com.github.alexmodguy.alexscaves.server.level.structure.piece.OceanTrenchStructurePiece;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * alexscaves_cave_biome_writes_once (Alex's Caves 2.0.2): OceanTrenchStructurePiece.postProcess (m_213694_) calls replaceBiomes
 * after every x row once it has dug anything, with the same arguments. The first call of a run goes ahead where it always did;
 * the later ones would write the same biomes again and are left out (see CaveBiomes). Carries none of Alex's Caves' code.
 */
@Mixin(value = OceanTrenchStructurePiece.class, remap = false)
public abstract class TrenchBiomesOnceMixin {
    @WrapOperation(method = "m_213694_", require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lcom/github/alexmodguy/alexscaves/server/level/structure/piece/OceanTrenchStructurePiece;replaceBiomes(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/resources/ResourceKey;I)V"))
    private void bons$biomesOnce(OceanTrenchStructurePiece piece, WorldGenLevel level, ResourceKey<Biome> biome, int below, Operation<Void> original,
                                 @Local(argsOnly = true) ChunkPos chunk, @Share("bons$biomesWritten") LocalBooleanRef written) {
        boolean repeat = written.get();
        written.set(true);
        if (CaveBiomes.METRICS) {
            CaveBiomes.CALLS.increment();
            if (repeat) CaveBiomes.REPEATED_CALLS.increment();
        }
        if (repeat && CaveBiomes.ACTIVE) return;
        if (repeat && CaveBiomes.VERIFY) {
            BlockPos corner = chunk.m_45615_();
            List<Object> before = CaveBiomes.snapshot(level, corner);
            original.call(piece, level, biome, below);
            CaveBiomes.compare(before, CaveBiomes.snapshot(level, corner), corner);
            return;
        }
        original.call(piece, level, biome, below);
    }
}