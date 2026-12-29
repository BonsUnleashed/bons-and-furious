package bons.furious.patch.climate_trace;

import com.yungnickyoung.minecraft.yungscavebiomes.world.NoiseSamplerBiomeHolder;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * Bons and Furious switch yungscavebiomes_frosted_fluid_places (YUNG's Cave Biomes 3.1.1 with Minecraft 1.21.1 world generation; both sides; since 1.1.4).
 *
 * <p>Why. YUNG's Cave Biomes keeps lava out of its Frosted Caves: at the end of every Aquifer.NoiseBasedAquifer.computeFluid it looks up the biome of the place, and in Frosted Caves
 * it makes the fluid water. A chunk asks for some 440 of these places, and at all but one or two of them the fluid is water already: then the answer changes nothing.
 *
 * <p>What the switch does. Where the fluid is water, YUNG's part is left out and the look-up is noted; what it would have left behind (the entry each climate tree found last)
 * is owed and found out when a later tie asks ({@link Places}). Everywhere else YUNG's part runs as it always did. Only for biome sources whose code is known ({@link Chain},
 * {@link Routes}).
 *
 * <p>Ported to 1.21.1: YUNG's Cave Biomes 3.1.1 keeps the source, the registry and the sampler of a chunk in the chunk's noise as 2.0.5 did, from the end of the biome step on.
 *
 * <p>The notes of a thread go on from chunk to chunk; they keep the biome source and the random state's sampler, never a chunk. The first notes of a run, and later one in many, are
 * made with YUNG's look-ups running as well, and compared; a difference is logged and switches this off. -Dbons_and_furious.frostedPlaces=false turns it off; .metrics=true prints
 * counts at JVM exit; .verify=true (rigs) compares all the time and leaves nothing out.
 */
public final class FrostedPlaces {
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.frostedPlaces.verify");
    static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.frostedPlaces.metrics");
    public static volatile boolean enabled = Trace.ENABLED && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.frostedPlaces", "true"));
    /** Places with water / left out / look-ups compared / differences. */
    public static final LongAdder WATERS = new LongAdder(), LEFT = new LongAdder(), CHECKED = new LongAdder(), WRONG = new LongAdder();
    private static final AtomicInteger COUNT = new AtomicInteger();
    private static final int FIRST = 4, EVERY = 256;
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static volatile boolean told;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious yungscavebiomes_frosted_fluid_places: places with water " + WATERS.sum()
                    + ", left out " + LEFT.sum() + ", compared " + CHECKED.sum() + ", different " + WRONG.sum() + "; debts settled " + Places.SETTLED.sum() + " with " + Places.LOOKS.sum()
                    + " looks, from the start " + Places.FORWARD.sum() + ", kept " + Trace.KEPT.sum() + ", wrong " + Trace.WRONG.sum() + (VERIFY ? " (verify mode, nothing left out)" : "")),
                    "Bons and Furious frosted places summary"));
        }
    }

    /** NoiseChunk, through its mixin: the random state it was made with. */
    public interface Made {
        RandomState bons$state();
    }

    /** What a chunk remembers. One that is blended with old terrain (an upgraded world) has a climate of its own, not the random state's: nothing is left out in it. */
    public static RandomState made(RandomState state, Blender blender) {
        return blender == Blender.empty() ? state : null;
    }

    /** This thread's notes. Held weakly: a debt keeps them alive, a thread of a pool keeps no world. */
    private static final class Here {
        WeakReference<Listed> list;
        /** The place YUNG's look-up is about to be compared at. */
        Listed compare;
    }

    private static final ThreadLocal<Here> HERE = ThreadLocal.withInitial(Here::new);

    private FrostedPlaces() {
    }

    /** The end of computeFluid, before YUNG's part: true when it would change nothing and its look-up was noted. */
    public static boolean leave(Aquifer.FluidStatus status, Object chunk, int x, int y, int z) {
        if (!enabled || Places.broken || status.at(Integer.MIN_VALUE) != WATER) return false;
        if (!(chunk instanceof NoiseSamplerBiomeHolder made) || made.getBiomeRegistry() == null || !(chunk instanceof Made m)) return false;
        RandomState state = m.bons$state();
        if (state == null) return false;
        try {
            Here here = HERE.get();
            Listed list = here.list == null ? null : here.list.get();
            if (list == null || list.source != made.getBiomeSource() || list.sampler != state.sampler() || list.full()) {
                list = Listed.of(made.getBiomeSource(), state.sampler());
                here.list = list == null ? null : new WeakReference<>(list);
                if (list == null) return false;
            }
            if (METRICS) WATERS.increment();
            if (list.compare) {
                here.compare = list;
                return false;
            }
            if (!list.add(x >> 2, y >> 2, z >> 2)) return false;
            if (METRICS) LEFT.increment();
            return true;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** The look-up in YUNG's part. */
    public static Holder<Biome> look(int x, int y, int z, Supplier<Holder<Biome>> original) {
        Here here = HERE.get();
        Listed list = here.compare;
        if (list == null) return original.get();
        here.compare = null;
        try {
            return list.compare(x, y, z, original);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** Places of one biome source in the order a thread met them. */
    static final class Listed extends Places {
        private static final int MOST = 1024;
        private final Routes routes;
        /** These look-ups are made as well. */
        final boolean compare;
        private int[] at = new int[3 * 64];
        private long[] asks = new long[64];
        private int n;
        /** Comparing: what each tree held after the last of them. */
        private final Object[] after;

        Listed(BiomeSource source, Climate.Sampler sampler, Routes routes, boolean compare) {
            super(source, sampler);
            this.routes = routes;
            this.compare = compare;
            after = compare ? new Object[routes.tree.length] : null;
            if (compare) Arrays.fill(after, this);
        }

        static Listed of(BiomeSource source, Climate.Sampler sampler) throws Throwable {
            Chain chain = Chain.flat(sampler) ? Chain.of(source) : null;
            Routes routes = chain == null ? null : chain.routes();
            if (routes == null) return null;
            if (!told) {
                told = true;
                Trace.LOGGER.info("Bons and Furious: yungscavebiomes_frosted_fluid_places applies (no biome look-up for a fluid that is water already){}",
                        VERIFY ? " - verify mode, nothing left out" : "");
            }
            int i = COUNT.getAndIncrement();
            return new Listed(source, sampler, routes, VERIFY || i < FIRST || i % EVERY == 0);
        }

        boolean full() {
            return n >= MOST;
        }

        private void put(int x, int y, int z, long bits) {
            if (n == asks.length) {
                asks = Arrays.copyOf(asks, n * 2);
                at = Arrays.copyOf(at, n * 6);
            }
            asks[n] = bits;
            at[3 * n] = x;
            at[3 * n + 1] = y;
            at[3 * n++ + 2] = z;
        }

        /** The look-up at this place is left out; false: it cannot be. */
        boolean add(int x, int y, int z) throws Throwable {
            long bits = routes.asks(x, z);
            if (bits == Routes.UNKNOWN) return false;
            owe(routes.tree, bits, n);
            put(x, y, z, bits);
            return true;
        }

        /** The look-up at this place is made, and every tree it can ask must hold what {@link Places} finds. */
        Holder<Biome> compare(int x, int y, int z, Supplier<Holder<Biome>> original) throws Throwable {
            long bits = routes.asks(x, z);
            if (bits == Routes.UNKNOWN) return original.get();
            for (long b = bits; b != 0; b &= b - 1) {
                int i = Long.numberOfTrailingZeros(b);
                Trace.Tree t = routes.tree[i];
                Trace.Owed owed = Trace.owed(t);
                if (owed != null && !owed.known) Trace.pay(t, owed);
                if (after[i] != t.bons$last().get()) note(t, n);     // first time, or somebody else asked it since
            }
            put(x, y, z, bits);
            Holder<Biome> biome;
            long asked;
            Trace.Look k = Trace.note();
            try {
                biome = original.get();
                asked = asked(k);
            } finally {
                k.close();
            }
            if (METRICS) CHECKED.increment();
            String wrong = (asked & ~bits) != 0 ? "another climate tree asked" : check(routes.tree, bits);
            for (long b = bits; b != 0; b &= b - 1) {
                int i = Long.numberOfTrailingZeros(b);
                after[i] = routes.tree[i].bons$last().get();
            }
            if (wrong != null) {
                WRONG.increment();
                if (WRONG.sum() <= 20) Trace.LOGGER.error("Bons and Furious: yungscavebiomes_frosted_fluid_places: {} at quart {} {} {}{}", wrong, x, y, z,
                        VERIFY ? "" : "; it is off for the rest of this run, every place is looked up");
                if (!VERIFY) enabled = false;
            }
            return biome;
        }

        @Override
        int count() {
            return n;
        }

        @Override
        long asks(int i) {
            return asks[i];
        }

        @Override
        long bit(Trace.Tree t) {
            return routes.bit(t);
        }

        @Override
        Trace.Skip frozen() {
            return mark();
        }

        @Override
        void look(int i) {
            source.getNoiseBiome(at[3 * i], at[3 * i + 1], at[3 * i + 2], sampler);
        }
    }
}
