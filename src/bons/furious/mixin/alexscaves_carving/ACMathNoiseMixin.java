package bons.furious.mixin.alexscaves_carving;

import bons.furious.patch.alexscaves_carving.ColumnNoise;
import com.github.alexmodguy.alexscaves.server.misc.ACMath;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * alexscaves_cave_noise_memo (Alex's Caves 2.0.2): ACMath.sampleNoise2D(int, int, float) and sampleNoise3D(int, int, int, float).
 * Their one call of ACSimplexNoise.noise goes through ColumnNoise, which remembers the last answer per column and noise for each
 * thread and calls the same function for everything else. A redirect, not a wrap: the misses must not box their arguments.
 * Carries none of Alex's Caves' code.
 */
@Mixin(value = ACMath.class, remap = false)
public abstract class ACMathNoiseMixin {
    @Redirect(method = "sampleNoise2D(IIF)F", require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lcom/github/alexmodguy/alexscaves/server/misc/ACSimplexNoise;noise(DD)D"))
    private static double bons$columnNoise2(double nx, double nz, int x, int z, float rate) {
        return ColumnNoise.noise2(nx, nz, x, z, rate);
    }

    @Redirect(method = "sampleNoise3D(IIIF)F", require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Lcom/github/alexmodguy/alexscaves/server/misc/ACSimplexNoise;noise(DDD)D"))
    private static double bons$columnNoise3(double nx, double ny, double nz, int x, int y, int z, float rate) {
        return ColumnNoise.noise3(nx, ny, nz, x, y, z, rate);
    }
}