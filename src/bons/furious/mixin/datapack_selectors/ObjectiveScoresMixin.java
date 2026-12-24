package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreList;
import bons.furious.patch.datapack_selectors.TrackedObjective;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): an Objective carries the list of its scores once a gated selector
 * asked about it (ScoreList). The list lives and dies with the objective; it is not saved or sent. No Minecraft code.
 */
@Mixin(value = Objective.class, remap = false)
public abstract class ObjectiveScoresMixin implements TrackedObjective {
    @Unique
    private volatile ScoreList bons$scoreList;

    @Override
    public ScoreList bons$scoreList() {
        return this.bons$scoreList;
    }

    @Override
    public void bons$setScoreList(ScoreList list) {
        this.bons$scoreList = list;
    }
}
