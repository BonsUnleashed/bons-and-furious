package bons.furious.patch.climate_trace;

import bons.pure.terrain.DensityAudit;
import bons.pure.terrain.MixinCensus;
import com.github.alexmodguy.alexscaves.server.config.BiomeGenerationConfig;
import com.github.alexmodguy.alexscaves.server.config.BiomeGenerationNoiseCondition;
import com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity;
import com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRegistry;
import com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator;
import com.mojang.datafixers.util.Pair;
import com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSlice;
import com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource;
import com.teamabnormals.blueprint.core.util.BiomeUtil;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Which code runs when a biome source is asked, and that none of it reads the height except through the climate depth (base of vanilla_climate_search_trace; what that is
 * good for: {@link ColumnPlan}).
 *
 * <p>Known sources: Minecraft's multi-noise source, and Blueprint's source around one (slices that ask the original, a list of climate points, a fixed biome, or a fixed biome
 * where the original has certain ones). Known code in the multi-noise source: Alex's Caves (its cave biomes, chosen by x and z, answer from a certain climate depth on),
 * Bons Ice Maze (by x and z, then by the biome), ElysiumAPI's replacers (by x, z and the biome) and TerraBlender (its regions, by x and z, then the climate trees). Each was
 * read, and the switches' guard rows hold it to the bytes that were read; a mixin nobody read, another source, another slice type: {@link #known} is false and every look-up
 * runs as it always did.
 */
final class Chain {
    private static final String AC = "com.github.alexmodguy.alexscaves.mixin.MultiNoiseBiomeSourceMixin";
    private static final String MAZE = "bons.icemaze.mixin.MultiNoiseBiomeSourceMixin", ELYSIUM = "net.jadenxgamer.elysium_api.impl.mixin.biome.MultiNoiseBiomeSourceMixin";
    private static final Set<String> SOURCE = Set.of(AC, MAZE, ELYSIUM, "terrablender.mixin.MixinMultiNoiseBiomeSource");
    private static final Set<String> LIST = Set.of("terrablender.mixin.MixinParameterList");
    /** Replaces the method that builds a tree, not the one that searches it. */
    private static final Set<String> TREE = Set.of("org.embeddedt.modernfix.common.mixin.perf.worldgen_allocation.ClimateRTreeMixin");
    private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();

    final boolean known;
    private final BiomeSource outer;
    /** The multi-noise source: the outer one or the one Blueprint's slices are laid around. */
    private final MultiNoiseBiomeSource source;
    /** Blueprint has an overlay for one of Bons Ice Maze's two biomes. */
    private final boolean maze;
    private volatile Routes routes;
    private volatile boolean lost;

    private Chain(BiomeSource outer, MultiNoiseBiomeSource source, boolean maze) {
        known = source != null;
        this.outer = outer;
        this.source = source;
        this.maze = maze;
    }

    static Chain of(BiomeSource source) {
        if (!(source instanceof Trace.Source s)) return new Chain(source, null, false);
        Chain c = (Chain) s.bons$chain();
        if (c == null) {
            String why;
            MultiNoiseBiomeSource inner = null;
            boolean maze = false;
            try {
                why = Code.UNKNOWN;
                if (why == null) {
                    if (source.getClass() == MultiNoiseBiomeSource.class) inner = (MultiNoiseBiomeSource) source;
                    else if (source.getClass().getName().equals("com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource")) inner = Slices.original(source);
                    if (inner == null) why = "a biome source of type " + source.getClass().getName();
                    else maze = Code.MAZE && inner != source && Slices.names(source);
                }
            } catch (Throwable t) {
                inner = null;
                why = "the check failed: " + t;
            }
            s.bons$chain(c = new Chain(source, inner, maze));
            if (inner == null && TOLD.add(why)) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace leaves the biome look-ups of a world as they are ({})", why);
        }
        return c;
    }

    /** Which climate trees its look-ups can ask, column by column; null: it cannot be said. */
    Routes routes() {
        Routes r = routes;
        if ((r == null || r.stale()) && !lost) {
            String why = "too many climate trees or slices, or a tree of an unknown kind";
            try {
                r = known ? Routes.of(this, outer, source) : null;
            } catch (Throwable t) {
                r = null;
                why = "the check failed: " + t;
            }
            if (r == null) lost = true;
            if (r == null && known && TOLD.add(why)) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace: no look-up is left out at known places in a world ({})", why);
            routes = r;
        }
        return r;
    }

    /** What the code merged into the climate classes says once for the whole run. */
    private static final class Code {
        /** Why nothing is known, or null. */
        static final String UNKNOWN;
        /** In the multi-noise source: Alex's Caves' cave biomes, Bons Ice Maze's patches, ElysiumAPI's replacers. */
        static final boolean RARE, MAZE, REPLACED;

        static {
            String why = null;
            Set<String> in = Set.of();
            try {
                String b = "net.minecraft.world.level.biome.Climate$";
                Class<?> tree = Class.forName(b + "RTree");
                String m = MixinCensus.unknown(MultiNoiseBiomeSource.class, SOURCE);
                if (m == null) m = MixinCensus.unknown(Climate.ParameterList.class, LIST);
                if (m == null) m = MixinCensus.unknown(tree, TREE);
                for (String c : new String[] {"RTree$Node", "RTree$SubTree", "RTree$Leaf", "Sampler", "TargetPoint", "Parameter"})
                    if (m == null) m = MixinCensus.unknown(Class.forName(b + c), Set.of());
                if (m == null) m = MixinCensus.unknown(Climate.class, Set.of());
                if (m == null) m = MixinCensus.unknown(FixedBiomeSource.class, Set.of());
                if (m != null) why = m + " changes them";
                else if (!Trace.Tree.class.isAssignableFrom(tree)) why = "the climate trees are not followed";
                in = MixinCensus.merged(MultiNoiseBiomeSource.class);
            } catch (Throwable t) {
                why = "the check failed: " + t;
            }
            UNKNOWN = why;
            RARE = in.contains(AC);
            MAZE = in.contains(Chain.MAZE);
            REPLACED = in.contains(ELYSIUM);
        }
    }

    /** Blueprint's source. Only loaded for one. */
    private static final class Slices {
        /** The multi-noise source the slices are laid around, or null when one of them does something unknown. */
        static MultiNoiseBiomeSource original(BiomeSource source) throws ReflectiveOperationException {
            if (MixinCensus.unknown(ModdedBiomeSource.class, Set.of()) != null) return null;
            Field original = ModdedBiomeSource.class.getDeclaredField("originalSource"), slices = ModdedBiomeSource.class.getDeclaredField("slices");
            original.setAccessible(true);
            slices.setAccessible(true);
            for (Object entry : (Object[]) slices.get(source)) {
                ModdedBiomeSlice slice = (ModdedBiomeSlice) ((Pair<?, ?>) entry).getSecond();
                if (slice.weight() != 0 && !plain(slice.provider())) return null;
            }
            Object o = original.get(source);
            return o != null && o.getClass() == MultiNoiseBiomeSource.class ? (MultiNoiseBiomeSource) o : null;
        }

        /** One of its overlays asks for one of Bons Ice Maze's two biomes. */
        static boolean names(BiomeSource source) throws ReflectiveOperationException {
            Field slices = ModdedBiomeSource.class.getDeclaredField("slices");
            slices.setAccessible(true);
            for (Object entry : (Object[]) slices.get(source)) {
                ModdedBiomeSlice slice = (ModdedBiomeSlice) ((Pair<?, ?>) entry).getSecond();
                if (slice.weight() == 0 || !(slice.provider() instanceof BiomeUtil.OverlayModdedBiomeProvider o)) continue;
                for (Pair<HolderSet<Biome>, BiomeSource> overlay : o.overlays())
                    for (Holder<Biome> h : overlay.getFirst()) if (Maze.is(h)) return true;
            }
            return false;
        }

        private static boolean plain(BiomeUtil.ModdedBiomeProvider p) {
            Class<?> c = p.getClass();
            if (MixinCensus.unknown(c, Set.of()) != null) return false;
            if (c == BiomeUtil.OriginalModdedBiomeProvider.class || c == BiomeUtil.MultiNoiseModdedBiomeProvider.class) return true;
            if (p instanceof BiomeUtil.BiomeSourceModdedBiomeProvider b) return b.biomeSource().getClass() == FixedBiomeSource.class;
            if (!(p instanceof BiomeUtil.OverlayModdedBiomeProvider o)) return false;
            for (Pair<?, BiomeSource> overlay : o.overlays()) if (overlay.getSecond().getClass() != FixedBiomeSource.class) return false;
            return true;
        }
    }

    /**
     * From this climate depth on, a look-up in the column of quart (x, z) can be answered before a climate tree is asked; infinity: nowhere. (Alex's Caves asks its conditions
     * about the depth last but one; every other part of a condition reads x and z only, so one call at the depth where its range begins answers for the column.)
     */
    float rare(int x, int z, Climate.Sampler sampler) throws Throwable {
        return Code.RARE ? Caves.first(source, x, z, sampler) : Float.POSITIVE_INFINITY;
    }

    /**
     * A look-up in this column can ask other trees when it is made in the middle of another one: Bons Ice Maze answers its patches with a look-up inside the look-up, and in that one
     * it stays silent. That only shows where one of Blueprint's overlays is about one of its two biomes.
     */
    boolean maze(int x, int z) throws Throwable {
        return maze && Maze.in(x, z);
    }

    /** ElysiumAPI's replacers are in the multi-noise source. */
    static boolean replaced() {
        return Code.REPLACED;
    }

    /**
     * Alex's Caves' own map may have the Abyssal Chasm in the column of quart (x, z). Its map is a pattern of cells by x and z, and each cell has a number that belongs to one of its
     * cave biomes; the biome itself has more conditions, which are not asked here. Without Alex's Caves' part in the multi-noise source that map is never asked, and no look-up
     * gives the chasm ({@link Routes#never} knows the other ways a biome can come from).
     */
    boolean chasm(int x, int z) throws Throwable {
        return Code.RARE && Caves.chasm(source, x, z);
    }

    /** Bons Ice Maze. Only loaded when its mixin is in the multi-noise source. By name: this mod is not needed to build ours. */
    private static final class Maze {
        private static final MethodHandle CURRENT, PATCH;
        private static final ResourceKey<?> FROM, TO;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.lookup();
                Class<?> state = Class.forName("bons.icemaze.IceMazeState");
                CURRENT = l.findStaticGetter(state, "current", state).asType(MethodType.methodType(Object.class));
                Method patch = state.getDeclaredMethod("inPatch", int.class, int.class);
                patch.setAccessible(true);
                PATCH = l.unreflect(patch).asType(MethodType.methodType(boolean.class, Object.class, int.class, int.class));
                FROM = (ResourceKey<?>) state.getField("SOURCE").get(null);
                TO = (ResourceKey<?>) state.getField("MAZE").get(null);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static boolean in(int x, int z) throws Throwable {
            Object state = (Object) CURRENT.invokeExact();
            return state != null && (boolean) PATCH.invokeExact(state, x, z);
        }

        @SuppressWarnings("unchecked")
        static boolean is(Holder<Biome> h) {
            return h.m_203565_((ResourceKey<Biome>) FROM) || h.m_203565_((ResourceKey<Biome>) TO);
        }
    }

    /** Alex's Caves. Only loaded when its mixin is in the multi-noise source. */
    private static final class Caves {
        private static final MethodHandle SEED, DIMENSION, DEPTH;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.lookup();
                SEED = getter(l, MultiNoiseBiomeSource.class, "lastSampledWorldSeed", long.class);
                DIMENSION = getter(l, MultiNoiseBiomeSource.class, "lastSampledDimension", ResourceKey.class);
                DEPTH = getter(l, BiomeGenerationNoiseCondition.class, "depth", float[].class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private static MethodHandle getter(MethodHandles.Lookup l, Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return l.unreflectGetter(f).asType(MethodType.methodType(type, owner));
        }

        static boolean chasm(MultiNoiseBiomeSource source, int x, int z) throws Throwable {
            BiomeGenerationNoiseCondition c = BiomeGenerationConfig.BIOMES.get(ACBiomeRegistry.ABYSSAL_CHASM);
            if (c == null) return false;
            VoronoiGenerator.VoronoiInfo info = ACBiomeRarity.getRareBiomeInfoForQuad((long) SEED.invokeExact(source), x, z);
            return info != null && ACBiomeRarity.getRareBiomeOffsetId(info) == c.getRarityOffset();
        }

        @SuppressWarnings("unchecked")
        static float first(MultiNoiseBiomeSource source, int x, int z, Climate.Sampler sampler) throws Throwable {
            VoronoiGenerator.VoronoiInfo info = ACBiomeRarity.getRareBiomeInfoForQuad((long) SEED.invokeExact(source), x, z);
            if (info == null) return Float.POSITIVE_INFINITY;
            int offset = ACBiomeRarity.getRareBiomeOffsetId(info);
            ResourceKey<Level> dimension = (ResourceKey<Level>) (ResourceKey<?>) (ResourceKey) DIMENSION.invokeExact(source);
            float first = Float.POSITIVE_INFINITY;
            for (BiomeGenerationNoiseCondition c : BiomeGenerationConfig.BIOMES.values()) {
                if (c.getRarityOffset() != offset) continue;
                float[] depth = (float[]) DEPTH.invokeExact(c);
                boolean everywhere = depth == null || depth.length < 2;
                if (c.test(x, 0, z, everywhere ? 0.0F : depth[0], sampler, dimension, info))
                    first = everywhere ? Float.NEGATIVE_INFINITY : Math.min(first, depth[0]);
            }
            return first;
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
                DensityFunction[] five = {sampler.f_207845_(), sampler.f_207846_(), sampler.f_207847_(), sampler.f_207848_(), sampler.f_207850_()};
                for (int i = 0; i < five.length && why == null; i++) if (walk.dependency(five[i]) != DensityAudit.XZ) why = "climate value " + i + " reads the height";
                walk.dependency(sampler.f_207849_());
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
