package bons.furious.mixin.distanthorizons_chunk_lod;

import bons.furious.patch.distanthorizons_chunk_lod.SavedSections;
import com.seibel.distanthorizons.core.api.internal.SharedApi;
import com.seibel.distanthorizons.core.world.AbstractDhWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** distanthorizons_saved_lod_direct_read (Distant Horizons 3.3.2, LGPL-3.0; both sides): when a world is left and when the next one starts. See {@link SavedSections}. */
@Mixin(value = SharedApi.class, remap = false)
public abstract class KnownEntriesResetMixin {
    @Inject(method = "setDhWorld", require = 1, allow = 1, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/seibel/distanthorizons/core/dataObjects/render/textures/BlockTextureRegistry;clear()V"))
    private static void bonsAndFurious$left(AbstractDhWorld world, CallbackInfo ci) {
        SavedSections.forget();
    }

    @Inject(method = "setDhWorld", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/util/threading/ThreadPoolUtil;setupThreadPools()V"))
    private static void bonsAndFurious$next(AbstractDhWorld world, CallbackInfo ci) {
        SavedSections.forget();
    }
}
