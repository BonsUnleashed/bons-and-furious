package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.LiveVertex;
import bons.furious.patch.valkyrien_rooms.Rooms;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.impl.shadow.DD;
import org.valkyrienskies.core.impl.shadow.DG;
import org.valkyrienskies.core.impl.shadow.DU;

/**
 * valkyrien_room_vertices (Valkyrien Skies 2.4.11, sealed rooms of ships). Whenever two rooms join or one falls apart, DU.v()
 * goes through all rooms and searches the whole list of vertices for the one that stands for the room, only to know whether
 * it still exists. The vertex knows that by itself now: the loop gets a list with that one entry, or an empty one.
 */
@Mixin(value = DU.class, remap = false)
public abstract class RoomListMixin {
    /** the room the loop is at, between its first two calls */
    @Unique
    private Map.Entry<DD, ?> bons$room;

    @ModifyExpressionValue(method = "v()V", at = @At(value = "INVOKE", target = "Ljava/util/Iterator;next()Ljava/lang/Object;", ordinal = 0))
    private Object bons$at(Object room) {
        this.bons$room = (Map.Entry<DD, ?>) room;
        return room;
    }

    @ModifyExpressionValue(method = "v()V", at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;"))
    private Collection<DG> bons$onlyThisOne(Collection<DG> all) {
        Map.Entry<DD, ?> room = this.bons$room;
        this.bons$room = null;
        if (!Rooms.on() || room == null || room.getKey() == null) return all;
        Object vertex = room.getKey().b;
        DG entry = vertex == null ? null : ((LiveVertex) vertex).bons$entry();
        if (Rooms.VERIFY) Rooms.VERTICES.count(bons$search(all, vertex) == entry ? null : "a room's vertex is " + (entry == null ? "alive" : "gone"));
        return entry == null ? Collections.emptyList() : Collections.singletonList(entry);
    }
    @Unique
    private static DG bons$search(Collection<DG> all, Object vertex) {
        for (DG e : all) if (e.a == vertex) return e;
        return null;
    }
}
