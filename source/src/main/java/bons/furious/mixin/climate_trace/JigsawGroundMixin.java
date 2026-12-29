package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.JigsawColumn;
import com.llamalad7.mixinextras.sugar.Local;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawConfig;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawGenerator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * lithostitched_jigsaw_biome_first (Lithostitched 1.8.1 with Minecraft 1.21.1 world generation).
 *
 * AlternateJigsawGenerator.generate rolls the first piece of a jigsaw structure, measures the ground under its middle and returns that place. Just before the ground is measured
 * the try ends here, empty, when the structure allows no biome the column has at any height (JigsawColumn.nowhere).
 *
 * Ported to 1.21.1: the generator takes the structure's pool aliases as well, and asks for its projection (AlternateJigsawConfig.startProjection) right before it measures.
 */
@Mixin(value = AlternateJigsawGenerator.class, remap = false)
public abstract class JigsawGroundMixin {
    @Inject(method = "generate(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;Ldev/worldgen/lithostitched/worldgen/structure/AlternateJigsawConfig;ZI"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/levelgen/structure/pools/alias/PoolAliasLookup;)Ljava/util/Optional;", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/worldgen/lithostitched/worldgen/structure/AlternateJigsawConfig;startProjection()Ljava/util/Optional;"))
    private static void bons$biomeFirst(Structure.GenerationContext context, AlternateJigsawConfig config, boolean vanilla, int size, BlockPos start,
            PoolAliasLookup aliases, CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir, @Local PoolElementStructurePiece piece) {
        if (JigsawColumn.nowhere(context, config, start, piece)) cir.setReturnValue(Optional.empty());
    }
}
