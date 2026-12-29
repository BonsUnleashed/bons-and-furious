package bons.furious.mixin.ambientsounds;

import agentcraft.consolidated.bons_pure_optimizations.team.creative.ambientsounds.condition.AcBiomeMatchCache;
import bons.furious.patch.ambientsounds.BiomeAnswers;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import team.creative.ambientsounds.condition.BiomeCondition;
import team.creative.ambientsounds.environment.BiomeEnvironment;

/**
 * ambientsounds_biome_match_cache (AmbientSounds 6.3.9 for NeoForge 1.21.1, client).
 *
 * checkBiome ran every biome regex against a freshly built identifier string on each environment scan, for a tag
 * condition once per tag of the biome. Since 1.1.3 the whole answer is kept per (condition list, biome) while the biome
 * keeps its tag set (BiomeAnswers); before, only single names were kept, at most 256 per pattern, which one forest of a
 * large pack (more than 300 biome tags) filled up. On a first question the old path runs unchanged: both regex checks go
 * through AcBiomeMatchCache.matches, a memo of the pure (pattern, identifier) result with weak pattern keys.
 */
@Mixin(value = BiomeEnvironment.BiomeArea.class, remap = false)
public abstract class BiomeAreaMixin {
    @Shadow
    @Final
    public Holder<Biome> biome;

    @Shadow
    @Final
    public ResourceLocation location;

    /**
     * @author BonsUnleashed
     * @reason One kept answer per condition list and biome instead of a regular expression per tag.
     */
    @Overwrite
    public boolean checkBiome(BiomeCondition[] conditions) {
        Object tags = this.biome instanceof Holder.Reference<?> r ? ((HolderReferenceTagsAccessor) (Object) r).bons$ambientTags() : null;
        Boolean known = tags == null ? null : BiomeAnswers.find(conditions, this.biome, tags);
        if (known != null) return known;
        boolean answer = false;
        for (BiomeCondition condition : conditions) {
            if (condition.tag()) {
                if (this.biome.tags().anyMatch(x -> AcBiomeMatchCache.matches(condition.pattern(), x.location()))) {
                    answer = true;
                    break;
                }
            } else if (AcBiomeMatchCache.matches(condition.pattern(), this.location)) {
                answer = true;
                break;
            }
        }
        return tags == null ? answer : BiomeAnswers.keep(conditions, this.biome, tags, answer);
    }

    /**
     * AmbientSounds compiles the tag test inside checkBiome to the synthetic method lambda$checkBiome$0. It gets the
     * same memoized body as the lambda above (which javac also names lambda$checkBiome$0; Mixin keeps one of the two
     * identical bodies under that name), so no copy of the old per-call regex test stays in the class.
     *
     * @author BonsUnleashed
     * @reason Same memoized tag test as in checkBiome.
     */
    @Overwrite(aliases = "lambda$checkBiome$0")
    private static boolean tagMatches(BiomeCondition condition, TagKey<Biome> x) {
        return AcBiomeMatchCache.matches(condition.pattern(), x.location());
    }
}
