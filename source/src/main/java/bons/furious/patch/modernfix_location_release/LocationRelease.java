package bons.furious.patch.modernfix_location_release;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.slf4j.Logger;

/**
 * Bons and Furious switch modernfix_bake_location_release (ModernFix 5.27.24+mc1.21.1 with dynamic resources, client).
 *
 * For each of the two model events ModernFix builds a list of every model location of the game (2.4 million in a large pack,
 * about 150 MB) and gives nearly every mod a map that looks at it. A mod that keeps that map, or the event, after the event keeps the
 * whole list alive for the rest of the session, although such mods only ask the map for single models, which does not use it.
 *
 * When an event is over, the maps handed out for it let go of the list. If one of them is asked for its keys, its entries or
 * containsKey later, the list is made again with ModernFix's own ModelLocationBuilder and then stays. Its four sources (blocks,
 * items, model keys, item model files) are remembered in the order they were read, because joining a world puts the registries in
 * another order. So every answer is the same, the order of the list included; get and put never needed the list.
 * Ported to 1.21.1: a model location holds its name instead of being one, and ModernFix also lists the item model files of the
 * resource packs; only the names the first three sources had not brought are remembered from there.
 * Runtime flag -Dbons_and_furious.modernfixBakeLocationRelease=false. ModernFix is LGPL-3.0; none of its code is carried.
 */
public final class LocationRelease {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.modernfixBakeLocationRelease", "true"));
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The maps handed out while the current thread posts a model event; null outside of one. */
    private static final ThreadLocal<ArrayList<Registry>> CURRENT = new ThreadLocal<>();

    private LocationRelease() {}

    /** On ModernFix's helper: the full list. */
    public interface Helper {
        Set<ModelResourceLocation> bons$allLocations();

        boolean bons$isFullList(Set<ModelResourceLocation> locations);

        void bons$dropLocations();
    }

    /** On the map a mod gets. */
    public interface Registry {
        Helper bons$helper();

        void bons$dropLocations();
    }

    public static void begin() {
        CURRENT.set(new ArrayList<>());
    }

    public static void handedOut(Object map) {
        ArrayList<Registry> maps = CURRENT.get();
        if (maps != null && map instanceof Registry r) maps.add(r);
    }

    public static void end() {
        ArrayList<Registry> maps = CURRENT.get();
        CURRENT.remove();
        if (maps == null || maps.isEmpty()) return;
        for (Registry r : maps) r.bons$dropLocations();          // first the maps: each notes whether it saw the full list
        for (Registry r : maps) r.bons$helper().bons$dropLocations();
        LOGGER.info("Bons and Furious: modernfix_bake_location_release let go of the model location list behind {} maps", maps.size());
    }

    public static void rebuilt() {
        LOGGER.info("Bons and Furious: a mod asked for the model location list after its event; built again");
    }
}
