package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.Trace;
import net.minecraft.world.level.biome.BiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * vanilla_climate_search_trace (Minecraft 1.21.1 world generation): a biome source remembers what Chain found out about it. No method of it is changed. Ported to 1.21.1: TerraBlender
 * copies the source for every chunk, with this field; Chain asks again when the object is not the one it was found out about.
 */
@Mixin(value = BiomeSource.class, remap = false)
public abstract class BiomeSourceTraceMixin implements Trace.Source {
    @Unique
    private transient volatile Object bons$chain;

    @Override
    public Object bons$chain() {
        return this.bons$chain;
    }

    @Override
    public void bons$chain(Object chain) {
        this.bons$chain = chain;
    }
}
