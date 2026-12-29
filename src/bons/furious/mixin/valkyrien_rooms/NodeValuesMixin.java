package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.NodeMap;
import bons.furious.patch.valkyrien_rooms.NodeValues;
import bons.furious.patch.valkyrien_rooms.Rooms;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.world.connectivity.DoubleAugmentation;

/**
 * valkyrien_room_values (Valkyrien Skies 2.4.11, sealed rooms of ships). Every node of the trees behind a room carries the sum of
 * the values below it in a hash map of its own, made anew on every change below it. The values are small arrays now.
 * The method that adds two parts asks for the size of both maps first and takes an empty map when both are empty: it is told
 * that they are empty, and the "empty map" it takes is the finished sum.
 */
@Mixin(targets = "org.valkyrienskies.core.impl.shadow.DU$a", remap = false)
public abstract class NodeValuesMixin implements NodeMap {
    @Mutable
    @Shadow
    @Final
    Object2DoubleMap<DoubleAugmentation> a;

    @Override
    public Object2DoubleMap<DoubleAugmentation> bons$values() {
        return this.a;
    }

    @Inject(method = "<init>(Lit/unimi/dsi/fastutil/objects/Object2DoubleMap;I)V", at = @At("RETURN"))
    private void bons$asArray(Object2DoubleMap<DoubleAugmentation> values, int unloaded, CallbackInfo ci) {
        if (Rooms.on()) this.a = NodeValues.of(values);
    }

    @ModifyExpressionValue(method = "a(Ljava/lang/Object;Ljava/lang/Object;)Lorg/valkyrienskies/core/impl/shadow/DU$a;",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/Object2DoubleMap;size()I"))
    private int bons$skipTheLoops(int size, @Local(argsOnly = true, ordinal = 0) Object one, @Local(argsOnly = true, ordinal = 1) Object two) {
        return Rooms.on() && NodeValues.known(((NodeMap) one).bons$values(), ((NodeMap) two).bons$values()) ? 0 : size;
    }

    @ModifyExpressionValue(method = "a(Ljava/lang/Object;Ljava/lang/Object;)Lorg/valkyrienskies/core/impl/shadow/DU$a;",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/objects/Object2DoubleMaps;emptyMap()Lit/unimi/dsi/fastutil/objects/Object2DoubleMap;"))
    private Object2DoubleMap<DoubleAugmentation> bons$sum(Object2DoubleMap<DoubleAugmentation> empty, @Local(argsOnly = true, ordinal = 0) Object one, @Local(argsOnly = true, ordinal = 1) Object two) {
        Object2DoubleMap<DoubleAugmentation> x = ((NodeMap) one).bons$values(), y = ((NodeMap) two).bons$values();
        if (!Rooms.on() || !NodeValues.known(x, y)) return empty;
        Object2DoubleMap<DoubleAugmentation> r = NodeValues.join(x, y, empty);
        if (Rooms.VERIFY) Rooms.VALUES.count(NodeValues.check(x, y, r));
        return r;
    }
}
