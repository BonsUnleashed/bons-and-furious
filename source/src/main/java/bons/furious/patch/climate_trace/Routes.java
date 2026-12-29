package bons.furious.patch.climate_trace;

import bons.pure.terrain.MixinCensus;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import terrablender.api.Region;
import terrablender.worldgen.IExtendedParameterList;

/**
 * Which climate trees a look-up of a biome source can ask in a column, whatever the height and the climate (base of yungscavebiomes_frosted_fluid_places). {@link Chain} says
 * which code runs; this is the part of it that picks the trees:
 *
 * <p>Minecraft's multi-noise source asks its one tree. With TerraBlender the list has a tree per region: a map by x and z picks the region, and where that tree answers
 * "deferred" the first region's tree is asked as well. A region without biomes has no tree, and a look-up that lands in one fails: nothing is said about its places.
 *
 * <p>A tree {@link #asks} does not name is not asked. One it names need not be asked: that is up to the answers.
 *
 * <p>Ported to 1.21.1: a source can be given another list, and a list another tree, while a world's data is read (Lithostitched), and with ModernFix a list has no tree before
 * its first search; {@link #stale} and {@link #tree(Climate.ParameterList)} are for that. Blueprint's slices are not among the known sources here.
 */
final class Routes {
    static final long UNKNOWN = -1L;
    private static final MethodHandle LIST, INDEX;

    static {
        try {
            MethodHandles.Lookup l = MethodHandles.lookup();
            Method list = MultiNoiseBiomeSource.class.getDeclaredMethod("parameters");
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
    private final MultiNoiseBiomeSource source;
    private final Climate.ParameterList<?> list;
    private final Regions regions;

    private Routes(Trace.Tree[] tree, MultiNoiseBiomeSource source, Climate.ParameterList<?> list, Regions regions) {
        this.tree = tree;
        this.source = source;
        this.list = list;
        this.regions = regions;
    }

    /** Null: it cannot be said. */
    static Routes of(MultiNoiseBiomeSource source) throws Throwable {
        List<Trace.Tree> trees = new ArrayList<>();
        Climate.ParameterList<?> list = (Climate.ParameterList<?>) LIST.invokeExact(source);
        Regions regions = null;
        if (MixinCensus.merged(Climate.ParameterList.class).contains("terrablender.mixin.MixinParameterList")) regions = Regions.of(list, trees);
        if (trees.isEmpty()) trees.add(tree(list));
        if (trees.size() > 62) return null;
        for (Trace.Tree t : trees) if (t == null || !Trace.facts(t).plain) return null;
        Routes routes = new Routes(trees.toArray(new Trace.Tree[0]), source, list, regions);
        if (regions != null) regions.ready(routes.tree);
        return routes;
    }

    /** The list's own tree. ModernFix makes it at the list's first search: that one is made here, inside a look, so it leaves nothing behind. */
    private static Trace.Tree tree(Climate.ParameterList<?> list) throws Throwable {
        Object t = (Object) INDEX.invokeExact(list);
        if (t == null) {
            Trace.Look k = Trace.blind();
            try {
                list.findValue(new Climate.TargetPoint(0L, 0L, 0L, 0L, 0L, 0L));
            } finally {
                k.close();
            }
            t = (Object) INDEX.invokeExact(list);
        }
        return (Trace.Tree) t;
    }

    /** The trees a look-up in the column of quart (x, z) can ask, one bit each; {@link #UNKNOWN}: it cannot be said (any more). */
    long asks(int x, int z) throws Throwable {
        return regions != null && regions.ready ? regions.asks(x, z) : stale() ? UNKNOWN : 1L;
    }

    /** The source has another list since, the list another tree, or TerraBlender has filled in its trees (or taken them away). */
    boolean stale() throws Throwable {
        if ((Climate.ParameterList<?>) LIST.invokeExact(source) != list) return true;
        if (regions != null && regions.list.isInitialized() != regions.ready) return true;
        return (regions == null || !regions.ready) && (Object) INDEX.invokeExact(list) != tree[0];
    }

    /** The bit of this tree; 0: not one of them. */
    long bit(Trace.Tree t) {
        for (int i = 0; i < tree.length; i++) if (tree[i] == t) return 1L << i;
        return 0L;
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
                Object t;
                try {
                    t = list.getTree(i);
                } catch (NullPointerException none) {            // a region that added no biomes
                    continue;
                }
                if (t == null) continue;
                asks[i] = 1L << trees.size();
                trees.add((Trace.Tree) t);
            }
            return new Regions(list, true, asks);
        }

        void ready(Trace.Tree[] tree) {
            if (!ready) return;
            for (int i = 0; i < asks.length; i++) if (asks[i] != 0 && deferred(tree[Long.numberOfTrailingZeros(asks[i])])) asks[i] |= asks[0];
        }

        @SuppressWarnings("unchecked")
        private static boolean deferred(Trace.Tree tree) {
            ResourceKey<Biome> placeholder = Region.DEFERRED_PLACEHOLDER;
            for (Object v : Trace.facts(tree).values) if (!(v instanceof Holder<?> h) || ((Holder<Biome>) h).is(placeholder)) return true;
            return false;
        }

        long asks(int x, int z) {
            if (!list.isInitialized()) return UNKNOWN;
            long a = asks[list.getUniqueness(x, 0, z)];
            return a == 0 ? UNKNOWN : a;
        }
    }
}
