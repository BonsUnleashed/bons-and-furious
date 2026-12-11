package bons.furious.mixin.vanilla_zero_term;

import bons.furious.patch.vanilla_zero_term.AddScratch;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_density_add_scratch (Minecraft 1.20.1 world generation; both sides): DensityFunctions$Ap2.fillArray (m_207362_).
 * HEAD (cancellable): an addition is filled as the original fills it, with the second array borrowed from a per-thread store
 * instead of allocated (AddScratch.fill); every other node type runs the original. An addition that
 * vanilla_density_zero_term_skip fills the short way for this provider is left alone, whichever of the two hooks runs
 * first. What a node is is decided once and kept in a field (a racing first fill decides the same). Records' fields are read
 * through @Shadow (argument1 f_208398_, argument2 f_208399_). No game code is carried: our own logic only.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.DensityFunctions$Ap2", remap = false)
public abstract class Ap2AddScratchMixin {
    @Shadow
    @Final
    private DensityFunction f_208398_;

    @Shadow
    @Final
    private DensityFunction f_208399_;

    @Unique
    private byte bons$addKind;

    @Inject(method = "m_207362_", at = @At("HEAD"), cancellable = true)
    private void bons$addScratch(double[] ds, DensityFunction.ContextProvider cp, CallbackInfo ci) {
        if (!AddScratch.ACTIVE) return;
        byte kind = this.bons$addKind;
        if (kind == AddScratch.UNDECIDED) {
            kind = AddScratch.kind(this, this.f_208398_, this.f_208399_);
            this.bons$addKind = kind;
        }
        if (kind == AddScratch.OTHER || (kind == AddScratch.ADD_ZERO_TERM && AddScratch.zeroTermFills(cp))) return;
        AddScratch.fill(ds, cp, this.f_208398_, this.f_208399_);
        ci.cancel();
    }
}
