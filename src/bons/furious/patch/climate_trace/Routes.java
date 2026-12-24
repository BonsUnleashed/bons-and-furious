package bons.furious.patch.climate_trace;

import bons.pure.terrain.MixinCensus;
import com.mojang.datafixers.util.Pair;
import com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSlice;
import com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource;
import com.teamabnormals.blueprint.core.util.BiomeUtil;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.jadenxgamer.elysium_api.Elysium;
import net.jadenxgamer.elysium_api.impl.biome.ElysiumBiomeHelper;
import net.jadenxgamer.elysium_api.impl.biome.ElysiumBiomeSource;
import net.jadenxgamer.elysium_api.impl.registry.ElysiumRegistries;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import terrablender.api.Region;
import terrablender.worldgen.IExtendedParameterList;

/**
 * Which climate trees a look-up of a biome source can ask in a column, whatever the height and the climate (base of alexscaves_chasm_map_first and
 * yungscavebiomes_frosted_fluid_places). {@link Chain} says which code runs; this is the part of it that picks the trees:
 *
 * <p>Minecraft's multi-noise source asks its one tree. With TerraBlender the list has a tree per region: a map by x and z picks the region, and where that tree answers
 * "deferred" the first region's tree is asked as well. ElysiumAPI and Bons Ice Maze ask for the same place again, so the same trees.
 *
 * <p>Blueprint picks a slice by x and z. A slice with a climate list of its own asks that tree, a slice around the original source asks the original's; and where the slice
 * answers "ask the next one", another is picked by the same number out of those left, the original source last.
 *
 * <p>A tree {@link #asks} does not name is not asked. One it names need not be asked: that is up to the answers.
 */
final class Routes {
    static final long UNKNOWN = -1L;
    private static final MethodHandle LIST, INDEX;

    static {
        try {
            MethodHandles.Lookup l = MethodHandles.lookup();
            Method list = MultiNoiseBiomeSource.class.getDeclaredMethod("m_274409_");
            list.setAccessible(true);
            LIST = l.unreflect(list).asType(MethodType.methodType(Climate.ParameterList.class, MultiNoiseBiomeSource.class));
            Class<?> tree = Class.forName("net.minecraft.world.level.biome.Climate$RTree");
            Field index = null;
            for (Field f : Climate.ParameterList.class.getDeclaredFields()) {
                if (f.getType() != tree) continue;
                if (index != null) throw new NoSuchFieldException("two climate trees in a climate list");
                index = f;
            }
            if (index == null) throw new NoSuchFieldException("no climate tree in a climate list");
            index.setAccessible(true);
            INDEX = l.unreflectGetter(index).asType(MethodType.methodType(Object.class, Climate.ParameterList.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** The trees by number (a bit of {@link #asks} each). */
    final Trace.Tree[] tree;
    private final Chain chain;
    private final MultiNoiseBiomeSource original;
    private final Regions regions;
    private final Slices slices;
    private volatile Never never;

    private record Never(ResourceKey<Biome> biome, boolean holds) {
    }

    private Routes(Trace.Tree[] tree, Chain chain, MultiNoiseBiomeSource original, Regions regions, Slices slices) {
        this.tree = tree;
        this.chain = chain;
        this.original = original;
        this.regions = regions;
        this.slices = slices;
    }

    /** Null: it cannot be said. {@code source}: the source this chain knows, {@code original} the multi-noise source in it. */
    static Routes of(Chain chain, BiomeSource source, MultiNoiseBiomeSource original) throws Throwable {
        List<Trace.Tree> trees = new ArrayList<>();
        Climate.ParameterList<?> list = (Climate.ParameterList<?>) LIST.invokeExact(original);
        Regions regions = null;
        if (MixinCensus.merged(Climate.ParameterList.class).contains("terrablender.mixin.MixinParameterList")) regions = Regions.of(list, trees);
        if (trees.isEmpty()) trees.add((Trace.Tree) (Object) INDEX.invokeExact(list));
        Slices slices = source == original ? null : Slices.of(source, trees);
        if (trees.size() > 62 || source != original && slices == null) return null;
        for (Trace.Tree t : trees) if (t == null || !Trace.facts(t).plain) return null;
        Routes routes = new Routes(trees.toArray(new Trace.Tree[0]), chain, original, regions, slices);
        if (regions != null) regions.ready(routes.tree);
        if (slices != null) slices.ready(routes.tree);
        return routes;
    }

    /** The trees a look-up in the column of quart (x, z) can ask, one bit each; {@link #UNKNOWN}: it cannot be said (any more). */
    long asks(int x, int z) throws Throwable {
        if (chain.maze(x, z)) return UNKNOWN;
        long own = regions == null ? 1L : regions.asks(x, z);
        return slices == null || own == UNKNOWN ? own : slices.asks(x, z, own);
    }

    /** TerraBlender has filled in its trees since (or taken them away). */
    boolean stale() {
        return regions != null && regions.list.isInitialized() != regions.ready;
    }

    /** The bit of this tree; 0: not one of them. */
    long bit(Trace.Tree t) {
        for (int i = 0; i < tree.length; i++) if (tree[i] == t) return 1L << i;
        return 0L;
    }

    /** No tree, slice or replacer gives this biome: a look-up only does where Alex's Caves answers before the trees are asked. */
    boolean never(ResourceKey<Biome> biome) {
        Never n = never;
        if (n == null || n.biome != biome) {
            boolean holds = slices == null || !slices.gives(biome);
            for (Trace.Tree t : tree) holds &= !names(t, biome);
            never = n = new Never(biome, holds);
        }
        return n.holds && !(Chain.replaced() && Replaced.gives(original, biome));
    }

    private static boolean names(Trace.Tree tree, ResourceKey<Biome> biome) {
        for (Object v : Trace.facts(tree).values) if (!(v instanceof Holder<?> h) || is(h, biome)) return true;
        return false;
    }

    @SuppressWarnings("unchecked")
    private static boolean is(Holder<?> h, ResourceKey<Biome> biome) {
        return ((Holder<Biome>) h).m_203565_(biome);
    }

    /** TerraBlender's trees of a climate list. Only loaded when its mixin is in Climate.ParameterList. */
    private static final class Regions {
        private final IExtendedParameterList<?> list;
        /** TerraBlender has filled in its trees; a list it does not (another dimension) keeps its one tree. */
        private final boolean ready;
        /** By region: its tree, and the first region's when that one can answer "deferred". 0: no tree. */
        private final long[] asks;

        private Regions(IExtendedParameterList<?> list, boolean ready, long[] asks) {
            this.list = list;
            this.ready = ready;
            this.asks = asks;
        }

        static Regions of(Climate.ParameterList<?> parameters, List<Trace.Tree> trees) {
            IExtendedParameterList<?> list = (IExtendedParameterList<?>) (Object) parameters;
            if (!list.isInitialized()) return new Regions(list, false, null);
            long[] asks = new long[list.getTreeCount()];
            for (int i = 0; i < asks.length; i++) {
                Object t = list.getTree(i);
                if (t == null) continue;
                asks[i] = 1L << trees.size();
                trees.add((Trace.Tree) t);
            }
            return new Regions(list, true, asks);
        }

        void ready(Trace.Tree[] tree) {
            if (!ready) return;
            for (int i = 0; i < asks.length; i++) if (asks[i] != 0 && names(tree[Long.numberOfTrailingZeros(asks[i])], Region.DEFERRED_PLACEHOLDER)) asks[i] |= asks[0];
        }

        long asks(int x, int z) {
            if (list.isInitialized() != ready) return UNKNOWN;
            if (!ready) return 1L;
            long a = asks[list.getUniqueness(x, 0, z)];
            return a == 0 ? UNKNOWN : a;
        }
    }

    /** Blueprint's source. Only loaded for one. */
    private static final class Slices {
        private static final int ORIGINAL = 0, CLIMATE = 1, FIXED = 2, OVERLAY = 3;
        private static final MethodHandle NUMBER, CLIMATES;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.lookup();
                Method number = ModdedBiomeSource.class.getDeclaredMethod("getPositionalRandom", int.class, int.class);
                number.setAccessible(true);
                NUMBER = l.unreflect(number);
                Field climates = BiomeUtil.MultiNoiseModdedBiomeProvider.class.getDeclaredField("biomes");
                climates.setAccessible(true);
                CLIMATES = l.unreflectGetter(climates).asType(MethodType.methodType(Climate.ParameterList.class, BiomeUtil.MultiNoiseModdedBiomeProvider.class));
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private final ModdedBiomeSource source;
        private final Object marker;
        private final int total;
        private final ModdedBiomeSlice[] slice;
        private final int[] kind;
        /** The slice's own tree. */
        private final int[] own;
        /** The slice can answer "ask the next one". */
        private final boolean[] next;

        private Slices(ModdedBiomeSource source, Object marker, int total, ModdedBiomeSlice[] slice) {
            this.source = source;
            this.marker = marker;
            this.total = total;
            this.slice = slice;
            kind = new int[slice.length];
            own = new int[slice.length];
            next = new boolean[slice.length];
        }

        /** Null: more slices than {@link #asks} can cross out. */
        static Slices of(BiomeSource s, List<Trace.Tree> trees) throws Throwable {
            ModdedBiomeSource source = (ModdedBiomeSource) s;
            Object[] pairs = (Object[]) field(source, "slices");
            if (pairs.length > 64) return null;
            ModdedBiomeSlice[] slice = new ModdedBiomeSlice[pairs.length];
            for (int i = 0; i < slice.length; i++) slice[i] = (ModdedBiomeSlice) ((Pair<?, ?>) pairs[i]).getSecond();
            Slices out = new Slices(source, field(source, "originalSourceMarker"), (Integer) field(source, "totalWeight"), slice);
            for (int i = 0; i < slice.length; i++) {
                BiomeUtil.ModdedBiomeProvider p = slice[i].provider();
                if (p instanceof BiomeUtil.MultiNoiseModdedBiomeProvider m) {
                    out.kind[i] = CLIMATE;
                    if (slice[i].weight() == 0) continue;        // never picked
                    out.own[i] = trees.size();
                    Climate.ParameterList<?> list = (Climate.ParameterList<?>) CLIMATES.invokeExact(m);
                    trees.add((Trace.Tree) (Object) INDEX.invokeExact(list));
                } else {
                    out.kind[i] = p instanceof BiomeUtil.OverlayModdedBiomeProvider ? OVERLAY : p instanceof BiomeUtil.OriginalModdedBiomeProvider ? ORIGINAL : FIXED;
                }
            }
            return out;
        }

        private static Object field(ModdedBiomeSource source, String name) throws ReflectiveOperationException {
            Field f = ModdedBiomeSource.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(source);
        }

        void ready(Trace.Tree[] tree) {
            boolean marked = false;                              // the original source itself never says so; should one of its climate entries, every slice around it may
            for (Trace.Tree t : tree) marked |= marks(t);
            for (int i = 0; i < slice.length; i++)
                next[i] = kind[i] == OVERLAY || kind[i] == CLIMATE && slice[i].weight() != 0 && marks(tree[own[i]]) || kind[i] != CLIMATE && marked;
        }

        private boolean marks(Trace.Tree tree) {
            for (Object v : Trace.facts(tree).values) if (!(v instanceof Holder<?> h) || h.m_203334_() == marker) return true;
            return false;
        }

        /** ModdedBiomeSource.getSlice with every "ask the next one" that can be said taken as said; {@code original}: the trees the original source asks here. */
        long asks(int x, int z, long original) throws Throwable {
            long number = (long) NUMBER.invokeExact(source, x, z), bits = 0, gone = 0;
            int left = total, i = 0, rest = left <= 0 ? 0 : Math.floorMod(number, left);
            while (left > 0 && i < slice.length) {
                if ((gone >>> i & 1) == 0 && (rest -= slice[i].weight()) < 0) {
                    if (kind[i] == CLIMATE) bits |= 1L << own[i];
                    else if (kind[i] != FIXED) bits |= original;
                    if (!next[i]) return bits;
                    gone |= 1L << i;
                    left -= slice[i].weight();
                    if (left > 0) rest = Math.floorMod(number, left);
                    i = 0;
                    continue;
                }
                i++;
            }
            return bits | original;
        }

        boolean gives(ResourceKey<Biome> biome) {
            for (ModdedBiomeSlice s : slice) {
                if (s.weight() == 0) continue;
                Set<Holder<Biome>> more = s.provider().getAdditionalPossibleBiomes(null);
                for (Holder<Biome> h : more) if (is(h, biome)) return true;
            }
            return false;
        }
    }

    /** ElysiumAPI's replacers. Only loaded when its mixin is in the multi-noise source. */
    private static final class Replaced {
        static boolean gives(MultiNoiseBiomeSource source, ResourceKey<Biome> biome) {
            if (!(source instanceof ElysiumBiomeSource s) || s.getDimension() == null) return false;
            for (ElysiumBiomeHelper.BiomeReplacer r : ElysiumBiomeHelper.biomesForDimension(s.getDimension())) if (r.withBiome().equals(biome)) return true;
            return Elysium.registryAccess.m_175515_(ElysiumRegistries.BIOME_REPLACER).m_123024_().anyMatch(r -> is(r.withBiome(), biome));
        }
    }
}
