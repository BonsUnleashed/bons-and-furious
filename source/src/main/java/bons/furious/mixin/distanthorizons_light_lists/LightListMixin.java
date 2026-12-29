package bons.furious.mixin.distanthorizons_light_lists;

import bons.furious.patch.distanthorizons_light_lists.LightLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** distanthorizons_light_list_growth (Distant Horizons 3.3.3, both sides): the light lists start small. See LightLists. */
@Mixin(targets = "com.seibel.distanthorizons.core.generation.DhLightingEngine$StableLightPosStack", remap = false)
public abstract class LightListMixin {
    @ModifyConstant(method = "<init>", constant = @Constant(intValue = 120000))
    private int bons$firstSize(int reserved) {
        return LightLists.first(reserved);
    }
}
