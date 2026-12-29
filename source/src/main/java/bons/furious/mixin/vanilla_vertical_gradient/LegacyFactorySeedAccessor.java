package bons.furious.mixin.vanilla_vertical_gradient;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** vanilla_vertical_gradient_random: the seed of a LegacyRandomSource factory. */
@Mixin(value = LegacyRandomSource.LegacyPositionalRandomFactory.class, remap = false)
public interface LegacyFactorySeedAccessor {
    @Accessor("seed")
    long bons$seed();
}
