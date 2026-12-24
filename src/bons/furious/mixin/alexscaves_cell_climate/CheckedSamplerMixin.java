package bons.furious.mixin.alexscaves_cell_climate;

import bons.furious.patch.alexscaves_cell_climate.CellClimate;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** alexscaves_cell_climate_memo: the result of the one-time purity check of a climate sampler lives on the sampler. */
@Mixin(value = Climate.Sampler.class, remap = false)
public abstract class CheckedSamplerMixin implements CellClimate.CheckedSampler {
    @Unique   // transient: Gson reads a record's non-transient fields as components and fails without an accessor
    private transient byte bons$cellCheck;

    @Override
    public byte bons$cellCheck() {
        return this.bons$cellCheck;
    }

    @Override
    public void bons$cellCheck(byte state) {
        this.bons$cellCheck = state;
    }
}
