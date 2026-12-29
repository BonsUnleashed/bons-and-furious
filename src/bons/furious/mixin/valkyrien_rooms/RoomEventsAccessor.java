package bons.furious.mixin.valkyrien_rooms;

import java.util.HashSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.valkyrienskies.core.impl.shadow.DU;

/** valkyrien_room_events: the waiting events of one graph. */
@Mixin(value = DU.class, remap = false)
public interface RoomEventsAccessor {
    @Accessor("i")
    HashSet<?> bons$splits();

    @Accessor("j")
    HashSet<?> bons$merges();
}
