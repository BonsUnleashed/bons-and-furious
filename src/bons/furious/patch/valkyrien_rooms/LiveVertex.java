package bons.furious.patch.valkyrien_rooms;

import org.valkyrienskies.core.impl.shadow.DG;

/** A vertex of a sealed-room graph (DE) that knows its entry (DG) in the graph's list; null once the graph has dropped it. */
public interface LiveVertex {
    DG bons$entry();

    void bons$entry(DG entry);
}
