package bons.furious.mixin.vanilla_light_sections;

import bons.furious.patch.vanilla_light_sections.LightSections;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_light_section_copies (Minecraft 1.20.1; both sides), part 1 of 2. The map of a light storage becomes a table whose
 * copies share everything that did not change (LightSections). The game's own copy() keeps calling clone() on it.
 */
@Mixin(value = DataLayerStorageMap.class, remap = false)
public abstract class SectionMapMixin {
    /** map */
    @Shadow
    @Final
    @Mutable
    protected Long2ObjectOpenHashMap<DataLayer> f_75518_;

    @Inject(method = "<init>(Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;)V", at = @At("RETURN"))
    private void bons$table(Long2ObjectOpenHashMap<DataLayer> map, CallbackInfo ci) {
        this.f_75518_ = LightSections.of(map);
    }
}
