package bons.furious.mixin.create_cutting_names;

import bons.furious.patch.create_cutting_names.CuttingNames;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.foundation.data.RuntimeDataGenerator;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;

/**
 * create_cutting_recipe_names (Create 6.0.8, both sides): cuttingRecipes returns first for an item name none of its three
 * expressions can match. See CuttingNames.
 */
@Mixin(value = RuntimeDataGenerator.class, remap = false)
public abstract class RuntimeDataGeneratorMixin {
    @WrapMethod(method = "cuttingRecipes")
    private static void bons$skipOtherNames(ResourceLocation itemId, Operation<Void> original) {
        if (CuttingNames.ENABLED && !CuttingNames.canMatch(itemId.m_135815_())) return;
        original.call(itemId);
    }
}
