package bons.furious.mixin.kelvin_gas_network;

import bons.furious.patch.kelvin_gas_network.GasCheck;
import bons.furious.patch.kelvin_gas_network.GasSolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.kelvin.api.DuctNetwork;
import org.valkyrienskies.kelvin.api.KelvinSolver;
import org.valkyrienskies.kelvin.impl.solvers.JacobiSolver;

/**
 * kelvin_gas_solver (Kelvin 0.5.0 inside Clockwork 0.5.6; server side). Kelvin's solver for one tick of the gas network is
 * replaced by GasSolver, which gives the same numbers to the last bit; a network GasSolver does not model runs through
 * Kelvin's own method as before.
 */
@Mixin(value = JacobiSolver.class, remap = false)
public abstract class JacobiSolverMixin {
    /** Kelvin's own method runs for the check */
    @Unique
    private boolean bons$own;

    @Inject(method = "step(Lorg/valkyrienskies/kelvin/api/DuctNetwork;I)V", at = @At("HEAD"), cancellable = true)
    private void bons$onArrays(DuctNetwork<?> network, int rounds, CallbackInfo ci) {
        if (this.bons$own || network == null) return;
        if (GasSolver.VERIFY) {
            this.bons$own = true;
            try {
                GasCheck.compare((KelvinSolver) this, GasSolver.kept(), network, rounds);
            } finally {
                this.bons$own = false;
            }
            return;
        }
        if (GasSolver.kept().step(network, rounds)) ci.cancel();
    }
}
