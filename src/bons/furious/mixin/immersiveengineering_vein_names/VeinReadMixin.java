package bons.furious.mixin.immersiveengineering_vein_names;

import blusunrize.immersiveengineering.api.excavator.MineralVein;
import bons.furious.patch.immersiveengineering_vein_names.VeinNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** immersiveengineering_shared_vein_names (Immersive Engineering 10.2.0-183): veins with the same mineral share its name. See VeinNames. */
@Mixin(value = MineralVein.class, remap = false)
public abstract class VeinReadMixin {
    @WrapOperation(method = "readFromNBT", at = @At(value = "NEW", target = "(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation bons$sharedName(String name, Operation<ResourceLocation> original) {
        if (!VeinNames.ENABLED) return original.call(name);
        ResourceLocation known = VeinNames.known(name);
        return known != null ? known : VeinNames.remember(name, original.call(name));
    }
}
