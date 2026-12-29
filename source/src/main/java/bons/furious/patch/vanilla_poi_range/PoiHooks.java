package bons.furious.patch.vanilla_poi_range;

import bons.furious.guard.StepHooks;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.tree.ClassNode;

/**
 * vanilla_poi_search_bounds asks for the sections of a column itself instead of through getInChunk, and relies on the distance
 * filter of getInRange. Checked once while PoiManager is put together: when another mod replaces one of the three methods or can
 * have a hook in one (Lithium replaces two of them), that mod's or the game's own search runs (StepHooks).
 */
final class PoiHooks {
    private static final Set<String> STEPS = Set.of("getInSquare", "getInRange", "getInChunk");
    private static final Set<String> KNOWN = Set.of();
    /** Why the switch stands aside, or null. */
    static volatile String foreign = "PoiManager was not checked";

    private PoiHooks() {
    }

    static void check(ClassNode target) {
        String why = StepHooks.find(target, STEPS, KNOWN);
        foreign = why;
        if (why != null) LogManager.getLogger("Bons and Furious").info("Bons and Furious: vanilla_poi_search_bounds steps aside: {}", why);
    }
}
