package bons.furious.patch.valkyrien_rooms;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import org.valkyrienskies.core.api.world.connectivity.DoubleAugmentation;

/** The values of one node (DU$a, which other classes cannot name). */
public interface NodeMap {
    Object2DoubleMap<DoubleAugmentation> bons$values();
}
