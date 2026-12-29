package bons.furious.patch.immersiveengineering_vein_names;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;

/**
 * Bons and Furious switch immersiveengineering_shared_vein_names (Immersive Engineering 12.4.2-194, server side of both).
 *
 * Immersive Engineering keeps every mineral vein it ever placed (hundreds of thousands in a large world) and gives each one its own
 * copy of the name of its mineral when the world is loaded, although there are only a few dozen minerals. Names are immutable, so veins
 * with the same mineral can keep the same one. Names that cannot be read fail as before, and the table stops growing at
 * 4,096 names.
 * Runtime flag -Dbons_and_furious.immersiveengineeringSharedVeinNames=false. No Immersive Engineering code is carried.
 */
public final class VeinNames {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.immersiveengineeringSharedVeinNames", "true"));
    private static final ConcurrentHashMap<String, ResourceLocation> NAMES = new ConcurrentHashMap<>();

    private VeinNames() {}

    public static ResourceLocation known(String name) {
        return NAMES.get(name);
    }

    public static ResourceLocation remember(String name, ResourceLocation location) {
        if (NAMES.size() >= 4096) return location;
        ResourceLocation first = NAMES.putIfAbsent(name, location);
        return first == null ? location : first;
    }
}
