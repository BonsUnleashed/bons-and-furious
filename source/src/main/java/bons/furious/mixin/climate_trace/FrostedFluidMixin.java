package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.FrostedPlaces;
import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * yungscavebiomes_frosted_fluid_places (YUNG's Cave Biomes 3.1.1): MixinSquared @TargetHandler injections into YUNG's frosted_caves.AquiferMixin.
 * yungscavebiomes_noLavaAquifersInFrostedCaves, merged into Aquifer.NoiseBasedAquifer.computeFluid.
 *
 * The handler looks up the biome of the place and turns the fluid into water in Frosted Caves. HEAD (cancellable): where the fluid is water already the handler is ended before
 * its look-up, and FrostedPlaces notes the place. The look-up itself is wrapped for the comparisons FrostedPlaces makes now and then; otherwise it passes. No code of the
 * mod is carried. require = 0: without YUNG's handler there is nothing to do. Priority 1500: applied after YUNG's mixin.
 * Ported to 1.21.1: YUNG's handler is the same code.
 */
@Mixin(value = Aquifer.NoiseBasedAquifer.class, priority = 1500, remap = false)
public abstract class FrostedFluidMixin {
    @Shadow @Final private NoiseChunk noiseChunk;

    @TargetHandler(mixin = "com.yungnickyoung.minecraft.yungscavebiomes.mixin.frosted_caves.AquiferMixin", name = "yungscavebiomes_noLavaAquifersInFrostedCaves")
    @Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true, require = 0, expect = 0)
    private void bons$waterAlready(int x, int y, int z, CallbackInfoReturnable<Aquifer.FluidStatus> theirs, CallbackInfo ci) {
        if (FrostedPlaces.leave(theirs.getReturnValue(), this.noiseChunk, x, y, z)) ci.cancel();
    }

    @TargetHandler(mixin = "com.yungnickyoung.minecraft.yungscavebiomes.mixin.frosted_caves.AquiferMixin", name = "yungscavebiomes_noLavaAquifersInFrostedCaves")
    @WrapOperation(method = "@MixinSquared:Handler", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"))
    private Holder<Biome> bons$compared(BiomeSource source, int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        return FrostedPlaces.look(x, y, z, () -> original.call(source, x, y, z, sampler));
    }
}
