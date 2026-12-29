package bons.furious.mixin.modernfix_location_release;

import bons.furious.patch.modernfix_location_release.LocationRelease;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.ForgeHooksClient;
import org.spongepowered.asm.mixin.Mixin;

/** modernfix_bake_location_release: the two places that post the model events. See LocationRelease. */
@Mixin(value = ForgeHooksClient.class, remap = false)
public abstract class BakeEventsMixin {
    @WrapMethod(method = "onModifyBakingResult")
    private static void bons$modifyBakingResult(Map<ResourceLocation, BakedModel> models, ModelBakery modelBakery, Operation<Void> original) {
        if (!LocationRelease.ENABLED) {
            original.call(models, modelBakery);
            return;
        }
        LocationRelease.begin();
        try {
            original.call(models, modelBakery);
        } finally {
            LocationRelease.end();
        }
    }

    @WrapMethod(method = "onModelBake")
    private static void bons$bakingCompleted(ModelManager modelManager, Map<ResourceLocation, BakedModel> models, ModelBakery modelBakery, Operation<Void> original) {
        if (!LocationRelease.ENABLED) {
            original.call(modelManager, models, modelBakery);
            return;
        }
        LocationRelease.begin();
        try {
            original.call(modelManager, models, modelBakery);
        } finally {
            LocationRelease.end();
        }
    }
}
