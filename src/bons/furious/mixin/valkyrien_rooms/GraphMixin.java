package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.LiveVertex;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.impl.shadow.DA;
import org.valkyrienskies.core.impl.shadow.DG;

/** valkyrien_room_vertices: the one place where the graph takes a vertex off its list. */
@Mixin(value = DA.class, remap = false)
public abstract class GraphMixin {
    @ModifyExpressionValue(method = "f(Lorg/valkyrienskies/core/impl/shadow/DB;)V", at = @At(value = "INVOKE", target = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object bons$gone(Object entry) {
        if (entry instanceof DG e) {
            Object v = e.a;
            if (v != null) ((LiveVertex) v).bons$entry(null);
        }
        return entry;
    }
}
