package bons.furious.patch.datapack_selectors;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): what an EntitySelector carries for the gate (implemented by
 * bons.furious.mixin.datapack_selectors.EntitySelectorScoreGateMixin): the gate its parse found (null: none) and the answer of
 * the findEntitiesRaw call that is running (ScoreGate.CLOSED outside one). Carries no Minecraft code.
 */
public interface GatedSelector {
    void bons$setScoreGate(ScoreGate gate);

    ScoreGate bons$scoreGate();

    byte bons$scoreAnswer();

    void bons$setScoreAnswer(byte answer);
}
