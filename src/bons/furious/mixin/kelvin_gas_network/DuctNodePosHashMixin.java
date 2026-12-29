package bons.furious.mixin.kelvin_gas_network;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.kelvin.api.DuctNodePos;

/**
 * kelvin_hash_codes (Kelvin 0.5.0 inside Clockwork 0.5.6; both sides). A duct position is the key of every
 * node of the gas network; its hash code goes through three numbers and the dimension's name on every look-up.
 * All fields are final, so the number is kept after the first time. It has to stay the same number: Kelvin's sums run in
 * the order of its hash maps.
 */
@Mixin(value = DuctNodePos.class, remap = false)
public abstract class DuctNodePosHashMixin {
    @Shadow
    @Final
    private double x, y, z;
    @Shadow
    @Final
    private ResourceLocation dimensionId;
    @Unique
    private int bons$hash;

    /**
     * @author Bons and Furious
     * @reason computed once (the same four values in the same way)
     */
    @Override
    @Overwrite
    public int hashCode() {
        int known = this.bons$hash;
        return known != 0 ? known : (this.bons$hash = this.bons$hash());
    }

    @Unique
    private int bons$hash() {
        int h = Double.hashCode(this.x);
        h = h * 31 + Double.hashCode(this.y);
        h = h * 31 + Double.hashCode(this.z);
        h = h * 31 + this.dimensionId.hashCode();
        return h;
    }
}
