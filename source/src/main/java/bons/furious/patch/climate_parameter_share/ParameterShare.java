package bons.furious.patch.climate_parameter_share;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import net.minecraft.world.level.biome.Climate;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_climate_parameter_sharing (Minecraft 1.21.1, both sides).
 *
 * The search trees that pick a biome hold seven climate ranges per node, each an object of its own: a million in a large pack
 * with a few hundred different values. Climate.Parameter is a record of two whole numbers, so nodes with the same range can
 * keep the same object. Done once per node, when the node is made; the search reads the same numbers.
 * Ported to 1.21.1: Climate.RTree.Node and Climate.Parameter are the same there; nothing differs.
 * Runtime flag -Dbons_and_furious.vanillaClimateParameterSharing=false.
 */
public final class ParameterShare {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.vanillaClimateParameterSharing", "true"));
    private static final int LIMIT = 1 << 16;
    private static final HashMap<Climate.Parameter, Climate.Parameter> KNOWN = new HashMap<>();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean announced;

    private ParameterShare() {}

    public static void share(Climate.Parameter[] space) {
        synchronized (KNOWN) {
            for (int i = 0; i < space.length; i++) {
                Climate.Parameter p = space[i];
                if (p == null || p.getClass() != Climate.Parameter.class) continue;
                Climate.Parameter first = KNOWN.size() < LIMIT ? KNOWN.putIfAbsent(p, p) : KNOWN.get(p);
                if (first != null) space[i] = first;
            }
            if (!announced) {
                announced = true;
                LOGGER.info("Bons and Furious: vanilla_climate_parameter_sharing keeps equal climate ranges of the biome search once");
            }
        }
    }
}
