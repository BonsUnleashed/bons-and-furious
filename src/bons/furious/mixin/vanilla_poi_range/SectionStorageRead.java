package bons.furious.mixin.vanilla_poi_range;

import java.util.Optional;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** vanilla_poi_search_bounds, part 2 of 2: SectionStorage.getOrLoad (m_63823_) and the storage's height (f_156618_), for PoiColumns. */
@Mixin(value = SectionStorage.class, remap = false)
public interface SectionStorageRead {
    @Invoker(value = "m_63823_", remap = false)
    Optional<?> bons$readSection(long sectionKey);

    @Accessor(value = "f_156618_", remap = false)
    LevelHeightAccessor bons$readHeight();
}