package bons.furious.patch.quark_lazy_attributes;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;

/**
 * Bons and Furious switch quark_item_attribute_map_lazy (Quark 4.1-487, both sides).
 *
 * Quark adds a map to every item stack for its attribute tooltips and creates it with the stack: 48 bytes for each stack in the
 * game, although only a stack whose tooltip is being drawn could ever put something in it.
 *
 * With the switch a new stack starts without the map. The two methods that hand it out or fill it (quark$getCapturedAttributes,
 * quark$capturePotionAttributes) create it first when it is missing; Quark also sets a new map at the start of getTooltipLines.
 * So every caller sees the same map as before, at the first moment it can be seen.
 *
 * Ported to 1.21.1: Quark 4.1-487 still has the map and the two methods, but no code of its own reads the map any more; other
 * mods can still ask for it through Quark's interface PseudoAccessorItemStack.
 *
 * Quark's field is reached through a handle. When the field cannot be found the switch is off and every stack gets its map as
 * before; one log line says so. Runtime flag -Dbons_and_furious.lazyItemAttributes=false. No Quark code is carried.
 */
public final class LazyAttributes {
    private static final VarHandle MAP = field();
    public static final boolean ENABLED = MAP != null && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.lazyItemAttributes", "true"));

    private LazyAttributes() {}

    private static VarHandle field() {
        try {
            return MethodHandles.privateLookupIn(ItemStack.class, MethodHandles.lookup()).findVarHandle(ItemStack.class, "capturedAttributes", Map.class);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LogManager.getLogger("Bons and Furious").warn("Bons and Furious: quark_item_attribute_map_lazy is off, Quark's map field was not found on the item stack ({})", e.toString());
            return null;
        }
    }

    /** Creates the stack's map when it is missing. */
    public static void mapFor(ItemStack stack) {
        Map<?, ?> map = (Map<?, ?>) MAP.get(stack);
        if (map == null) MAP.set(stack, (Map<?, ?>) new HashMap<Object, Object>());
    }
}
