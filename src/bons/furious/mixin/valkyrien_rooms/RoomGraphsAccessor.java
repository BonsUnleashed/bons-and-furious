package bons.furious.mixin.valkyrien_rooms;

import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.valkyrienskies.core.impl.shadow.DW;
import org.valkyrienskies.core.impl.shadow.DY;

/** valkyrien_room_events: the two graphs of every dimension. */
@Mixin(value = DW.class, remap = false)
public interface RoomGraphsAccessor {
    @Accessor("e")
    Map<String, DY> bons$graphs();
}
