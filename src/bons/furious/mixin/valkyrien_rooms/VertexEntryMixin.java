package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.LiveVertex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.impl.shadow.DE;
import org.valkyrienskies.core.impl.shadow.DG;

/** valkyrien_room_vertices: DA.e makes an entry for a new vertex and puts it into the list right away. */
@Mixin(value = DG.class, remap = false)
public abstract class VertexEntryMixin {
    @Inject(method = "<init>(Lorg/valkyrienskies/core/impl/shadow/DE;)V", at = @At("RETURN"))
    private void bons$known(DE vertex, CallbackInfo ci) {
        Object v = vertex, me = this;
        if (v != null) ((LiveVertex) v).bons$entry((DG) me);
    }
}
