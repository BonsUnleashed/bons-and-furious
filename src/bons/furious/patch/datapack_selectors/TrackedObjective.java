package bons.furious.patch.datapack_selectors;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): the score list an Objective carries once a gated selector asked
 * about it (implemented by bons.furious.mixin.datapack_selectors.ObjectiveScoresMixin; null before). Carries no Minecraft code.
 */
public interface TrackedObjective {
    ScoreList bons$scoreList();

    void bons$setScoreList(ScoreList list);
}
