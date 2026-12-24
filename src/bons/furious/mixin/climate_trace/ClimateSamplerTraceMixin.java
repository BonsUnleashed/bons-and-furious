package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.Trace;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * vanilla_climate_search_trace (Minecraft 1.20.1 world generation): a climate sampler remembers whether its values besides the depth read x and z only (Chain.flat). No method of it
 * is changed. Transient: Gson reads a record's other fields as components.
 */
@Mixin(value = Climate.Sampler.class, remap = false)
public abstract class ClimateSamplerTraceMixin implements Trace.Flat {
    @Unique
    private transient volatile byte bons$flat;

    @Override
    public byte bons$flat() {
        return this.bons$flat;
    }

    @Override
    public void bons$flat(byte flat) {
        this.bons$flat = flat;
    }
}
