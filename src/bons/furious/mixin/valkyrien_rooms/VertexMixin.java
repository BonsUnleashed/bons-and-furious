package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.LiveVertex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.core.impl.shadow.DE;
import org.valkyrienskies.core.impl.shadow.DG;

/** valkyrien_room_vertices: a vertex knows its entry in the graph's list. */
@Mixin(value = DE.class, remap = false)
public abstract class VertexMixin implements LiveVertex {
    @Unique
    private DG bons$entry;

    @Override
    public DG bons$entry() {
        return this.bons$entry;
    }

    @Override
    public void bons$entry(DG entry) {
        this.bons$entry = entry;
    }
}
