package bons.furious.mixin.ambientsounds;

import java.util.Set;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * ambientsounds_biome_match_cache (client): read access to Holder.Reference.tags (tags), the
 * immutable set Holder.Reference.bindTags (bindTags) replaces on every tag reload. BiomeAnswers keeps a biome's answer
 * only while this object stays the same. Adds no behaviour and carries no Minecraft code.
 */
@Mixin(value = Holder.Reference.class, remap = false)
public interface HolderReferenceTagsAccessor {
    @Accessor(value = "tags", remap = false)
    Set<?> bons$ambientTags();
}
