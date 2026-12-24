package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.JigsawColumn;
import com.llamalad7.mixinextras.sugar.Local;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawConfig;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawGenerator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * lithostitched_jigsaw_biome_first (Lithostitched 1.4.11 with Minecraft 1.20.1 world generation).
 *
 * AlternateJigsawGenerator.generate rolls the first piece of a jigsaw structure, measures the ground under its middle and returns that place. Just before the ground is measured
 * the try ends here, empty, when the structure allows no biome the column has at any height (JigsawColumn.nowhere).
 */
@Mixin(value = AlternateJigsawGenerator.class, remap = false)
public abstract class JigsawGroundMixin {
    @Inject(method = "generate(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;Ldev/worldgen/lithostitched/worldgen/structure/AlternateJigsawConfig;ZI"
            + "Lnet/minecraft/core/BlockPos;)Ljava/util/Optional;", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/worldgen/lithostitched/worldgen/structure/AlternateJigsawConfig;projectStartToHeightmap()Ljava/util/Optional;"))
    private static void bons$biomeFirst(Structure.GenerationContext context, AlternateJigsawConfig config, boolean vanilla, int size, BlockPos start,
            CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir, @Local PoolElementStructurePiece piece) {
        if (JigsawColumn.nowhere(context, config, start, piece)) cir.setReturnValue(Optional.empty());
    }
}
