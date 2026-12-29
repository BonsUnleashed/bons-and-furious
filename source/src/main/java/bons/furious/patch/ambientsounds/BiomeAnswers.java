package bons.furious.patch.ambientsounds;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * ambientsounds_biome_match_cache (AmbientSounds 6.3.9 for NeoForge 1.21.1, client): the answer of one condition list for one biome, kept
 * while the biome keeps its tag set.
 *
 * AmbientSounds asks "does this biome match one of these conditions" for every sound region and every biome around the
 * player. A tag condition is tried against EVERY tag of the biome. In a large pack one forest carries more than 300 tags
 * (2,222 biome tags in all), so the older memo of single names (AcBiomeMatchCache, at most 256 names per pattern) was
 * full after the first forest and ran the regular expressions again for every further name. Here one lookup answers the
 * whole question.
 *
 * Exact: the answer depends only on the list (built once per configuration load, never changed), the biome's name and
 * its tags. Holder.Reference.bindTags replaces the immutable tag set on every tag reload, so another set object means
 * "ask again". Lists and biomes are held weakly: neither a reloaded sound configuration nor the biomes of a server the
 * player left are kept alive. Per thread, like the older memo. No Minecraft class is used, so the test can run alone.
 */
public final class BiomeAnswers {
    private record Answer(Object tags, boolean value) {
    }

    private static final ThreadLocal<Map<Object, Map<Object, Answer>>> KEPT = ThreadLocal.withInitial(WeakHashMap::new);

    private BiomeAnswers() {
    }

    /** The kept answer, or null when this list was not asked about this biome with this tag set yet. */
    public static Boolean find(Object conditions, Object biome, Object tags) {
        Map<Object, Answer> byBiome = KEPT.get().get(conditions);
        Answer answer = byBiome == null ? null : byBiome.get(biome);
        return answer != null && answer.tags == tags ? (Boolean) answer.value : null;
    }

    /** Keeps the answer and returns it. */
    public static boolean keep(Object conditions, Object biome, Object tags, boolean value) {
        KEPT.get().computeIfAbsent(conditions, list -> new WeakHashMap<>()).put(biome, new Answer(tags, value));
        return value;
    }

    /** Test support: {condition lists kept, answers kept} on this thread. */
    static int[] sizes() {
        int answers = 0;
        for (Map<Object, Answer> m : KEPT.get().values()) answers += m.size();
        return new int[] {KEPT.get().size(), answers};
    }
}
