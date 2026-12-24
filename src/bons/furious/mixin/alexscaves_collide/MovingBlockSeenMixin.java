package bons.furious.mixin.alexscaves_collide;

import bons.furious.patch.alexscaves_collide.OnDemandShapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * alexscaves_collide_on_demand: notes that a moving block entity exists (AbstractMovingBlockEntity's only constructor), so the
 * search for them is made from then on. Before the first one is created that search can only come back empty.
 */
@Mixin(targets = "com.github.alexmodguy.alexscaves.server.entity.item.AbstractMovingBlockEntity", remap = false)
public abstract class MovingBlockSeenMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void bons$acMovingBlockSeen(CallbackInfo ci) {
        OnDemandShapes.movingBlocks = true;
    }
}