package bons.furious.mixin.vanilla_vertical_gradient;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** vanilla_vertical_gradient_random: the two halves of a XoroshiroRandomSource factory's seed. */
@Mixin(value = XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class, remap = false)
public interface XoroshiroFactorySeedAccessor {
    @Accessor("seedLo")
    long bons$seedLo();

    @Accessor("seedHi")
    long bons$seedHi();
}
