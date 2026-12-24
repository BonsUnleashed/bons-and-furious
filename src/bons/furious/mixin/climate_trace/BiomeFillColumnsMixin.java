package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.BiomeColumns;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_biome_fill_columns (Minecraft 1.20.1 world generation).
 *
 * NoiseBasedChunkGenerator.doCreateBiomes (m_224291_) picks the resolver it fills a new chunk's biomes with: the generator's biome source, wrapped when the chunk is blended with
 * old terrain or comes from an old world. When it is the plain source, BiomeColumns takes its place for this one fill; it asks the same source, a few times per column
 * instead of once per 4 blocks of height, and answers every cell with the same biome.
 */
@Mixin(value = NoiseBasedChunkGenerator.class, remap = false)
public abstract class BiomeFillColumnsMixin {
    @ModifyExpressionValue(method = "m_224291_", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/BelowZeroRetrogen;m_204531_("
            + "Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/chunk/ChunkAccess;)Lnet/minecraft/world/level/biome/BiomeResolver;"))
    private BiomeResolver bons$byColumn(BiomeResolver resolver, Blender blender, RandomState state, StructureManager structures, ChunkAccess chunk) {
        return BiomeColumns.of(resolver, ((ChunkGenerator) (Object) this).m_62218_(), state, chunk);
    }
}
