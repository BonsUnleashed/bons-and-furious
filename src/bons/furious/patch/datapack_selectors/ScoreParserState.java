package bons.furious.patch.datapack_selectors;

import java.util.Map;
import net.minecraft.advancements.critereon.MinMaxBounds;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): state an EntitySelectorParser carries while it parses one
 * selector (implemented by bons.furious.mixin.datapack_selectors.EntitySelectorParserScoresMixin). Carries no Minecraft code.
 */
public interface ScoreParserState {
    /** The selector is "@e" and every predicate added so far came from a type= or tag= option. */
    boolean bons$onlyTypeAndTag();

    /** The type or tag option handler has just added its predicate to such a selector. */
    void bons$typeOrTagAdded();

    /** The scores option handler made its (still empty) map. */
    void bons$noteScores(Map<String, MinMaxBounds.Ints> scores);

    /** The scores option handler is about to add its predicate: the map is complete. */
    void bons$offerScores();
}
