package bons.furious.mixin.vanilla_light_sections;

import bons.furious.patch.vanilla_light_sections.TopSections;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_light_section_copies, part 2 of 2: the sky light's list of the highest section of every column, which is copied
 * together with the sections (TopSections).
 */
@Mixin(targets = "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap", remap = false)
public abstract class TopSectionsMixin {
    /** topSections */
    @Shadow
    @Final
    @Mutable
    Long2IntOpenHashMap f_75901_;

    @Inject(method = "<init>(Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;Lit/unimi/dsi/fastutil/longs/Long2IntOpenHashMap;I)V", at = @At("RETURN"))
    private void bons$table(Long2ObjectOpenHashMap<DataLayer> map, Long2IntOpenHashMap tops, int lowest, CallbackInfo ci) {
        this.f_75901_ = TopSections.of(tops);
    }
}
