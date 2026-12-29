package bons.furious.mixin.vanilla_vertical_gradient;

import bons.furious.patch.vanilla_vertical_gradient.PositionalFloat;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Objects;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_vertical_gradient_random: inside its band the vertical gradient (bedrock floor and roof, the deepslate transition,
 * a data pack's own bands) makes a positional random for every block and takes one float from it. For the game's own factories the
 * float is computed directly; the random is left out (null) and its nextFloat call answers with that float. A condition belongs to
 * one chunk's surface pass on one thread: its superclass already keeps its last answer in plain fields.
 *
 * <p>Ported to 1.21.1: compute() is the same there. ModernFix gives the condition a test() of its own that calls compute() without the
 * superclass' memory of the last answer; the float is then made and read inside that one call, as here.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$VerticalGradientConditionSource$1VerticalGradientCondition", remap = false)
public abstract class VerticalGradientConditionMixin {
    @Unique
    private float bons$gradientFloat;

    @WrapOperation(method = "compute()Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;at(III)Lnet/minecraft/util/RandomSource;"))
    private RandomSource bons$floatWithoutRandom(PositionalRandomFactory factory, int x, int y, int z, Operation<RandomSource> original) {
        if (!PositionalFloat.knows(factory)) return Objects.requireNonNull(original.call(factory, x, y, z));
        this.bons$gradientFloat = PositionalFloat.at(factory, x, y, z);
        return null;
    }

    @WrapOperation(method = "compute()Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextFloat()F"))
    private float bons$takeFloat(RandomSource random, Operation<Float> original) {
        return random == null ? this.bons$gradientFloat : original.call(random);
    }
}
