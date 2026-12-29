package bons.furious.mixin.jei_shared_tags;

import bons.furious.patch.jei_shared_tags.TagShare;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** jei_shared_item_tags (JEI 15.71.0.224, client): the private copy of the item data is shared between ingredients. See TagShare. */
@Mixin(targets = "mezz.jei.common.ingredients.itemStacks.NormalizedTypedItemStack", remap = false)
public abstract class NormalizedTypedItemStackTagMixin {
    @WrapOperation(method = "<init>", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lmezz/jei/common/ingredients/itemStacks/NormalizedTypedItemStack;copyTag(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;"))
    private static CompoundTag bons$sharedCopy(CompoundTag tag, Operation<CompoundTag> original) {
        return tag != null && TagShare.ENABLED ? TagShare.copy(tag) : original.call(tag);
    }
}
