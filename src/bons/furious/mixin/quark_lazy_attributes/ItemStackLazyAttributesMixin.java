package bons.furious.mixin.quark_lazy_attributes;

import bons.furious.patch.quark_lazy_attributes.LazyAttributes;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * quark_item_attribute_map_lazy (Quark 4.0-460, both sides): works on the members Quark's own ItemStackMixin (priority 1000) has
 * merged into ItemStack, so it applies after it. The constructor no longer stores a new map; the two methods below create it when
 * it is missing. The field itself is reached through LazyAttributes: Mixin looks up @Shadow members before any mixin is merged, so
 * a field that another mixin adds cannot be shadowed. See LazyAttributes.
 */
@Mixin(value = ItemStack.class, priority = 1500, remap = false)
public abstract class ItemStackLazyAttributesMixin {
    @WrapWithCondition(method = "<init>*", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/item/ItemStack;capturedAttributes:Ljava/util/Map;"))
    private boolean bons$noMapYet(ItemStack self, Map<?, ?> map) {
        return !LazyAttributes.ENABLED;
    }

    @Inject(method = "quark$getCapturedAttributes", at = @At("HEAD"))
    private void bons$mapForReader(CallbackInfoReturnable<Map<?, ?>> cir) {
        if (LazyAttributes.ENABLED) LazyAttributes.mapFor((ItemStack) (Object) this);
    }

    @Inject(method = "quark$capturePotionAttributes", at = @At("HEAD"))
    private void bons$mapForPotion(List<?> attributes, CallbackInfo ci) {
        if (LazyAttributes.ENABLED) LazyAttributes.mapFor((ItemStack) (Object) this);
    }
}
