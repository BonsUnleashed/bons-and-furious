package bons.furious.mixin.immersiveengineering_vein_names;

import blusunrize.immersiveengineering.api.excavator.MineralVein;
import bons.furious.patch.immersiveengineering_vein_names.VeinNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * immersiveengineering_shared_vein_names (Immersive Engineering 12.4.2-194): veins with the same mineral share its name. See VeinNames.
 *
 * <p>Ported to 1.21.1: MineralVein.readFromNBT makes the name with ResourceLocation.parse. A name that cannot be parsed throws there as
 * before, and readFromNBT gives null for that vein as before.
 */
@Mixin(value = MineralVein.class, remap = false)
public abstract class VeinReadMixin {
    @WrapOperation(method = "readFromNBT", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/resources/ResourceLocation;parse(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation bons$sharedName(String name, Operation<ResourceLocation> original) {
        if (!VeinNames.ENABLED) return original.call(name);
        ResourceLocation known = VeinNames.known(name);
        return known != null ? known : VeinNames.remember(name, original.call(name));
    }
}
