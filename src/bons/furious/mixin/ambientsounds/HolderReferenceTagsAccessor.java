package bons.furious.mixin.ambientsounds;

import java.util.Set;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * ambientsounds_biome_match_cache (Minecraft 1.20.1, client): read access to Holder.Reference.tags (f_205749_), the
 * immutable set Holder.Reference.bindTags (m_205769_) replaces on every tag reload. BiomeAnswers keeps a biome's answer
 * only while this object stays the same. Adds no behaviour and carries no Minecraft code.
 */
@Mixin(value = Holder.Reference.class, remap = false)
public interface HolderReferenceTagsAccessor {
    @Accessor(value = "f_205749_", remap = false)
    Set<?> bons$ambientTags();
}
