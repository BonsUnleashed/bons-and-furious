package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.FrostedPlaces;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * yungscavebiomes_frosted_fluid_places (Minecraft 1.20.1 world generation): a chunk's noise remembers the random state it was made with, unless it is blended with old terrain. The
 * look-ups FrostedPlaces leaves out are noted with that random state's climate sampler, which outlives the chunk. Nothing else of the class is changed.
 */
@Mixin(value = NoiseChunk.class, remap = false)
public abstract class NoiseChunkMadeMixin implements FrostedPlaces.Made {
    @Unique
    private RandomState bons$state;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void bons$madeWith(int cells, RandomState state, int x, int z, NoiseSettings noise, DensityFunctions.BeardifierOrMarker beard, NoiseGeneratorSettings settings,
            Aquifer.FluidPicker fluids, Blender blender, CallbackInfo ci) {
        this.bons$state = FrostedPlaces.made(state, blender);
    }

    @Override
    public RandomState bons$state() {
        return this.bons$state;
    }
}
