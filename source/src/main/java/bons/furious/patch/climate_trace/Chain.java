package bons.furious.patch.climate_trace;

import bons.pure.terrain.DensityAudit;
import bons.pure.terrain.MixinCensus;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Which code runs when a biome source is asked, and that none of it reads the height except through the climate depth (base of vanilla_climate_search_trace; what that is
 * good for: {@link ColumnPlan}).
 *
 * <p>Known source: Minecraft's multi-noise source. Known code in it: TerraBlender (its regions, by x and z, then the climate trees). Known code that is merged into the climate
 * classes and changes no look-up: Lithostitched (reads and replaces the list of climate points while a world's data is read) and ModernFix (builds the list's tree at the first
 * search instead of at once). Each was read, and the switches' guard rows hold it to the bytes that were read; a mixin nobody read (Biolith and C2ME's native search among them)
 * or another source (Lithostitched's own around a multi-noise source, made for data packs that inject biomes): {@link #known} is false and every look-up runs as it always did.
 *
 * <p>Ported to 1.21.1: Alex's Caves and ElysiumAPI's replacers are not in this chain on 1.21.1, and Blueprint's source has not been read there; Lithostitched and ModernFix
 * are new in it. Lithostitched's ParameterListAccessor only adds setters, but marks them @Mutable, which the census does not take for a plain accessor: it is named here.
 */
final class Chain {
    private static final Set<String> SOURCE = Set.of("terrablender.mixin.MixinMultiNoiseBiomeSource", "dev.worldgen.lithostitched.mixin.common.mnbs.MNBSMixin");
    private static final Set<String> LIST = Set.of("terrablender.mixin.MixinParameterList", "org.embeddedt.modernfix.common.mixin.perf.worldgen_allocation.ClimateParameterListMixin",
            "dev.worldgen.lithostitched.mixin.common.mnbs.ParameterListAccessor");
    private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();

    final boolean known;
    /** The source this was found out about. TerraBlender copies a source with all its fields, this object among them. */
    private final BiomeSource asked;
    private volatile Routes routes;
    private volatile boolean lost;

    private Chain(BiomeSource asked, boolean known) {
        this.known = known;
        this.asked = asked;
    }

    static Chain of(BiomeSource source) {
        if (!(source instanceof Trace.Source s)) return new Chain(source, false);
        Chain c = (Chain) s.bons$chain();
        if (c == null || c.asked != source) {
            String why = Code.UNKNOWN;
            if (why == null && source.getClass() != MultiNoiseBiomeSource.class) why = "a biome source of type " + source.getClass().getName();
            s.bons$chain(c = new Chain(source, why == null));
            if (why != null && TOLD.add(why)) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace leaves the biome look-ups of a world as they are ({})", why);
        }
        return c;
    }

    /** Which climate trees its look-ups can ask, column by column; null: it cannot be said. */
    Routes routes() {
        Routes r = routes;
        if (lost) return r;
        String why = "too many climate trees, or a tree of an unknown kind";
        try {
            if (r != null && !r.stale()) return r;
            r = known ? Routes.of((MultiNoiseBiomeSource) asked) : null;
        } catch (Throwable t) {
            r = null;
            why = "the check failed: " + t;
        }
        if (r == null) lost = true;
        if (r == null && known && TOLD.add(why)) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace: no look-up is left out at known places in a world ({})", why);
        return routes = r;
    }

    /** What the code merged into the climate classes says once for the whole run. */
    private static final class Code {
        /** Why nothing is known, or null. */
        static final String UNKNOWN;

        static {
            String why = null;
            try {
                String b = "net.minecraft.world.level.biome.Climate$";
                Class<?> tree = Class.forName(b + "RTree");
                String m = MixinCensus.unknown(MultiNoiseBiomeSource.class, SOURCE);
                if (m == null) m = MixinCensus.unknown(Climate.ParameterList.class, LIST);
                for (String c : new String[] {"RTree", "RTree$Node", "RTree$SubTree", "RTree$Leaf", "Sampler", "TargetPoint", "Parameter"})
                    if (m == null) m = MixinCensus.unknown(Class.forName(b + c), Set.of());
                if (m == null) m = MixinCensus.unknown(Climate.class, Set.of());
                if (m != null) why = m + " changes them";
                else if (!Trace.Tree.class.isAssignableFrom(tree)) why = "the climate trees are not followed";
            } catch (Throwable t) {
                why = "the check failed: " + t;
            }
            UNKNOWN = why;
        }
    }

    /** The sampler's five values besides the depth read x and z only, and all six are functions of the place alone. Asked of a RandomState's sampler: a chunk's is made from it. */
    static boolean flat(Climate.Sampler sampler) {
        if (!((Object) sampler instanceof Trace.Flat f)) return false;
        byte b = f.bons$flat();
        if (b == 0) {
            String why = null;
            try {
                DensityAudit.Walk walk = new DensityAudit.Walk();
                DensityFunction[] five = {sampler.temperature(), sampler.humidity(), sampler.continentalness(), sampler.erosion(), sampler.weirdness()};
                for (int i = 0; i < five.length && why == null; i++) if (walk.dependency(five[i]) != DensityAudit.XZ) why = "climate value " + i + " reads the height";
                walk.dependency(sampler.depth());
                if (walk.refusal != null) why = walk.refusal;
            } catch (Throwable t) {
                why = "the check failed: " + t;
            }
            f.bons$flat(b = why == null ? (byte) 1 : (byte) 2);
            if (why != null && TOLD.add(why)) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace leaves the biome look-ups of a world as they are ({})", why);
        }
        return b == 1;
    }
}
