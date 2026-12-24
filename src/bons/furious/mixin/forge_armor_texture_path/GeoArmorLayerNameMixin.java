package bons.furious.mixin.forge_armor_texture_path;

import bons.furious.patch.forge_armor_texture_path.ArmorTextureNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import software.bernie.geckolib.renderer.layer.ItemArmorGeoLayer;

/**
 * geckolib_armor_texture_path (GeckoLib 4.8.4, client only): the String.format call of ItemArmorGeoLayer.getVanillaArmorResource,
 * which mirrors Forge's method for armour worn by GeckoLib mobs, gives the text remembered for the same values and format locale
 * (ArmorTextureNames). The item's getArmorTexture is still asked every time. GeckoLib is MIT licensed; none of its code is
 * carried.
 */
@Mixin(value = ItemArmorGeoLayer.class, remap = false)
public abstract class GeoArmorLayerNameMixin {
    @WrapOperation(method = "getVanillaArmorResource", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String bons$armorTextureName(String format, Object[] values, Operation<String> original) {
        return ArmorTextureNames.format(format, values, original);
    }
}
