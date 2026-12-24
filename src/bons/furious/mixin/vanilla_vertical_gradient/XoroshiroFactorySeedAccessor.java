package bons.furious.mixin.vanilla_vertical_gradient;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** f_190123_ / f_190124_ XoroshiroPositionalRandomFactory.seedLo / seedHi. */
@Mixin(value = XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class, remap = false)
public interface XoroshiroFactorySeedAccessor {
    @Accessor("f_190123_")
    long bons$seedLo();

    @Accessor("f_190124_")
    long bons$seedHi();
}
