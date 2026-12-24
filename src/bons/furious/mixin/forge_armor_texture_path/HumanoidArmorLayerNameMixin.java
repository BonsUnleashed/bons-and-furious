package bons.furious.mixin.forge_armor_texture_path;

import bons.furious.patch.forge_armor_texture_path.ArmorTextureNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Locale;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_armor_texture_path (Forge 47.4 on Minecraft 1.20.1, client only): both String.format calls of Forge's
 * HumanoidArmorLayer.getArmorResource (the texture name, and the "_overlay" part of a dyed piece) give the text remembered for
 * the same values (ArmorTextureNames). Everything else in the method stays: the material's name is read and split, the item's
 * getArmorTexture is asked, and Minecraft's own location map is used. Other mods' hooks at the head of the method (CIT
 * Reforged) run before it as always.
 */
@Mixin(value = HumanoidArmorLayer.class, remap = false)
public abstract class HumanoidArmorLayerNameMixin {
    @WrapOperation(method = "getArmorResource", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;format(Ljava/util/Locale;Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/String;"))
    private String bons$armorTextureName(Locale locale, String format, Object[] values, Operation<String> original) {
        return ArmorTextureNames.format(locale, format, values, original);
    }
}
