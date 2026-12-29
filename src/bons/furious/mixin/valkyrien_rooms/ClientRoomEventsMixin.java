package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.Rooms;
import java.util.HashSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.impl.game.ships.ShipObjectClientWorld;
import org.valkyrienskies.core.impl.shadow.DT;
import org.valkyrienskies.core.impl.shadow.DW;
import org.valkyrienskies.core.impl.shadow.DY;

/**
 * valkyrien_room_events (Valkyrien Skies 2.4.11, client). The graphs note every joining and splitting of rooms for the server,
 * which reads and empties the notes every tick. The client has graphs of its own, and nobody ever reads or empties their notes:
 * some 2,700 for every visit to a large ship stay until the world is left. They are emptied once per client tick now.
 */
@Mixin(value = ShipObjectClientWorld.class, remap = false)
public abstract class ClientRoomEventsMixin {
    @Shadow
    @Final
    private DW connectivityHandler;

    @Inject(method = "postTick()V", at = @At("RETURN"))
    private void bons$forget(CallbackInfo ci) {
        if (!Rooms.on()) return;
        Object rooms = this.connectivityHandler;
        for (DY graphs : ((RoomGraphsAccessor) rooms).bons$graphs().values()) {
            bons$empty(graphs.a());
            bons$empty(graphs.b());
        }
    }

    @Unique
    private static void bons$empty(DT graph) {
        Object o = graph;
        if (!(o instanceof RoomEventsAccessor events)) return;
        HashSet<?> splits = events.bons$splits(), merges = events.bons$merges();
        int n = splits.size() + merges.size();
        if (n == 0) return;
        Rooms.EVENTS.addAndGet(n);
        splits.clear();
        merges.clear();
    }
}
