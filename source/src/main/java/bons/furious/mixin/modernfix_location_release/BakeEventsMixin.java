package bons.furious.mixin.modernfix_location_release;

import bons.furious.patch.modernfix_location_release.LocationRelease;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Map;
import net.minecraft.client.resources.model.AtlasSet;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;

/** modernfix_bake_location_release: the two places that post the model events. See LocationRelease.
 * Ported to 1.21.1: the first one also passes the stitched block and item textures on, untouched here. */
@Mixin(value = ClientHooks.class, remap = false)
public abstract class BakeEventsMixin {
    @WrapMethod(method = "onModifyBakingResult")
    private static void bons$modifyBakingResult(Map<ModelResourceLocation, BakedModel> models, Map<ResourceLocation, AtlasSet.StitchResult> stitchResults,
                                                  ModelBakery modelBakery, Operation<Void> original) {
        if (!LocationRelease.ENABLED) {
            original.call(models, stitchResults, modelBakery);
            return;
        }
        LocationRelease.begin();
        try {
            original.call(models, stitchResults, modelBakery);
        } finally {
            LocationRelease.end();
        }
    }

    @WrapMethod(method = "onModelBake")
    private static void bons$bakingCompleted(ModelManager modelManager, Map<ModelResourceLocation, BakedModel> models, ModelBakery modelBakery, Operation<Void> original) {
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
