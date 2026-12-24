package bons.furious.mixin.distanthorizons_frame;

import bons.furious.patch.distanthorizons_frame.HiddenClouds;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.common.render.openGl.generic.GlGenericObjectRenderer;
import com.seibel.distanthorizons.core.render.RenderParams;
import com.seibel.distanthorizons.core.render.renderer.RenderableBoxGroup;
import com.seibel.distanthorizons.core.wrapperInterfaces.minecraft.IProfilerWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** distanthorizons_hidden_clouds: GlGenericObjectRenderer.render leaves the cloud groups out that {@link HiddenClouds} names. */
@Mixin(value = GlGenericObjectRenderer.class, remap = false)
public abstract class HiddenCloudsMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void bons$cloudsHidden(RenderParams params, IProfilerWrapper profiler, boolean ssao, CallbackInfo ci) {
        HiddenClouds.begin();
    }

    @WrapOperation(method = "render", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/seibel/distanthorizons/core/render/renderer/RenderableBoxGroup;preRender(Lcom/seibel/distanthorizons/api/methods/events/sharedParameterObjects/DhApiRenderParam;)V"))
    private void bons$leaveOutHiddenCloud(RenderableBoxGroup group, DhApiRenderParam params, Operation<Void> original) {
        if (!HiddenClouds.leaveOut(group)) original.call(group, params);
    }

    /** Verification runs only: the event's answer for that group (the second of render's three fireAllEvents calls). */
    @ModifyExpressionValue(method = "render", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/seibel/distanthorizons/coreapi/DependencyInjection/ApiEventInjector;fireAllEvents(Ljava/lang/Class;Ljava/lang/Object;)Z"))
    private boolean bons$cloudAnswer(boolean cancelled) {
        HiddenClouds.answered(cancelled);
        return cancelled;
    }
}
