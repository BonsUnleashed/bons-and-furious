package bons.furious.mixin.geckolib_shared_frames;

import bons.furious.patch.geckolib_shared_frames.FrameShare;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.loading.json.typeadapter.BakedAnimationsAdapter;
import software.bernie.geckolib.loading.math.MathValue;

/** geckolib_shared_keyframes (GeckoLib 4.9.3, client): equal keyframes of the loaded animations are stored once. See FrameShare. */
@Mixin(value = BakedAnimationsAdapter.class, remap = false)
public abstract class AnimationsAdapterMixin {
    @ModifyReturnValue(method = "buildKeyframeStack", at = @At("RETURN"))
    private KeyframeStack<Keyframe<MathValue>> bons$firstEqual(KeyframeStack<Keyframe<MathValue>> stack) {
        return FrameShare.ENABLED ? FrameShare.share(stack) : stack;
    }
}
