package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreList;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): every new Score reports itself to its objective's score list, if
 * that objective has one (ScoreList.made). require = 0: without it the gate never answers and every scan is vanilla's. No
 * Minecraft code.
 */
@Mixin(value = Score.class, remap = false)
public abstract class ScoreMadeMixin {
    @Inject(method = "<init>(Lnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;Ljava/lang/String;)V", require = 0,
            at = @At("RETURN"))
    private void bons$scoreMade(Scoreboard board, Objective objective, String holder, CallbackInfo ci) {
        ScoreList.made((Score) (Object) this, objective);
    }
}
