package bons.furious.mixin.vanilla_vertical_gradient;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** f_188586_ LegacyPositionalRandomFactory.seed. */
@Mixin(value = LegacyRandomSource.LegacyPositionalRandomFactory.class, remap = false)
public interface LegacyFactorySeedAccessor {
    @Accessor("f_188586_")
    long bons$seed();
}
