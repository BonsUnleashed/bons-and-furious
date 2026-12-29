package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreList;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import org.apache.commons.lang3.mutable.MutableBoolean;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_selector_score_gate (Minecraft 1.21.1, both sides): getOrCreatePlayerScore, the only place where a scoreboard makes a
 * score, shows each new one with its holder to its objective's score list, if that objective has one (ScoreList.asked; the
 * method's own MutableBoolean says whether the score is new). loadPlayerScores, which puts scores from a save in place, drops
 * all lists. The score passes through unchanged. require = 0: without it the gate never answers and every scan is vanilla's.
 * No Minecraft code.
 *
 * Ported to 1.21.1: Score has no holder and no objective there, and its constructor no arguments (1.20.1: a hook in it).
 */
@Mixin(value = Scoreboard.class, remap = false)
public abstract class ScoreboardMadeMixin {
    @ModifyExpressionValue(method = "getOrCreatePlayerScore(Lnet/minecraft/world/scores/ScoreHolder;Lnet/minecraft/world/scores/Objective;Z)Lnet/minecraft/world/scores/ScoreAccess;",
            require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/scores/PlayerScores;getOrCreate(Lnet/minecraft/world/scores/Objective;Ljava/util/function/Consumer;)Lnet/minecraft/world/scores/Score;"))
    private Score bons$scoreMade(Score score, @Local(argsOnly = true) ScoreHolder holder, @Local(argsOnly = true) Objective objective, @Local MutableBoolean made) {
        ScoreList.asked(score, objective, holder, made.isTrue());
        return score;
    }

    @Inject(method = "loadPlayerScores", require = 0, at = @At("RETURN"))
    private void bons$scoresLoaded(CallbackInfo ci) {
        ScoreList.loaded((Scoreboard) (Object) this);
    }
}
