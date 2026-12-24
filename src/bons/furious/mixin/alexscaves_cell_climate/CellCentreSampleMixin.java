package bons.furious.mixin.alexscaves_cell_climate;

import bons.furious.patch.alexscaves_cell_climate.CellClimate;
import com.github.alexmodguy.alexscaves.server.config.BiomeGenerationNoiseCondition;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * alexscaves_cell_climate_memo (Alex's Caves 2.0.2): the one Climate.Sampler.sample call (m_183445_) of
 * BiomeGenerationNoiseCondition.test(int, int, int, float, ...), at the centre of the rare-biome cell, goes through CellClimate,
 * which remembers the sampler's answers per point. A redirect, not a wrap: the arguments must not be boxed. The deprecated
 * test(EventReplaceBiome, ...) is left alone. Carries none of Alex's Caves' code.
 */
@Mixin(value = BiomeGenerationNoiseCondition.class, remap = false)
public abstract class CellCentreSampleMixin {
    @Redirect(method = "test(IIIFLnet/minecraft/world/level/biome/Climate$Sampler;Lnet/minecraft/resources/ResourceKey;Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;)Z",
            require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Climate$Sampler;m_183445_(III)Lnet/minecraft/world/level/biome/Climate$TargetPoint;"))
    private Climate.TargetPoint bons$cellCentreSample(Climate.Sampler sampler, int x, int y, int z) {
        return CellClimate.sample(sampler, x, y, z);
    }
}
