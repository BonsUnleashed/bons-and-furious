package bons.furious.mixin.kelvin_gas_network;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.kelvin.api.GasType;

/**
 * kelvin_hash_codes (Kelvin 0.5.0 inside Clockwork 0.5.6; both sides). A gas is the key of every mass in the gas
 * network; its hash code goes through a name, two resource locations and six numbers on every look-up.
 * All fields are final, so the number is kept after the first time. It has to stay the same number: Kelvin's sums run in
 * the order of its hash maps.
 */
@Mixin(value = GasType.class, remap = false)
public abstract class GasTypeHashMixin {
    @Shadow
    @Final
    private String name;
    @Shadow
    @Final
    private ResourceLocation resourceLocation, iconLocation;
    @Shadow
    @Final
    private double density, viscosity, specificHeatCapacity, thermalConductivity, sutherlandConstant, adiabaticIndex;
    @Unique
    private int bons$hash;

    /**
     * @author Bons and Furious
     * @reason computed once (the same nine values in the same way)
     */
    @Override
    @Overwrite
    public int hashCode() {
        int known = this.bons$hash;
        return known != 0 ? known : (this.bons$hash = this.bons$hash());
    }

    @Unique
    private int bons$hash() {
        int h = this.name.hashCode();
        h = h * 31 + this.resourceLocation.hashCode();
        h = h * 31 + Double.hashCode(this.density);
        h = h * 31 + Double.hashCode(this.viscosity);
        h = h * 31 + Double.hashCode(this.specificHeatCapacity);
        h = h * 31 + Double.hashCode(this.thermalConductivity);
        h = h * 31 + Double.hashCode(this.sutherlandConstant);
        h = h * 31 + Double.hashCode(this.adiabaticIndex);
        h = h * 31 + this.iconLocation.hashCode();
        return h;
    }
}
