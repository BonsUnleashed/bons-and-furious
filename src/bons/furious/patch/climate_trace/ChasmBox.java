package bons.furious.patch.climate_trace;

import com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRegistry;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * Bons and Furious switch alexscaves_chasm_map_first (Alex's Caves 2.0.2 with Minecraft 1.20.1 world generation; both sides; since 1.1.4). SRG member names.
 *
 * <p>Why. Alex's Caves keeps shipwrecks and ocean monuments away from its Abyssal Chasm: before each of them is placed it asks for the biome of every 4x4x4 cell within 29 blocks,
 * over 3,000 biome look-ups with a climate sample each, and looks for the chasm among them. Shipwrecks are tried in every biome, on land too, and mods add their own kinds, so
 * in a pack this is among the dearest questions of world generation.
 *
 * <p>What the switch does. The chasm only comes from Alex's Caves' own map of rare caves, a pattern of large cells by x and z. When none of the 225 columns lies in one of the
 * chasm's cells, the answer cannot hold the chasm, and Alex's Caves gets an empty one: it does nothing with it, as it would with the full one. Near a cell of the chasm
 * everything is asked as before. Only for biome sources whose code is known ({@link Chain}), where no climate entry, slice or replacer gives the chasm ({@link Routes#never}).
 *
 * <p>What the look-ups would have left behind (the entry each climate tree found last) is owed and found out when a later tie asks ({@link Places}).
 *
 * <p>The first questions of a run, and later one in many, are asked in full and compared; a difference is logged and switches this off. -Dbons_and_furious.chasmBox=false turns
 * it off; .metrics=true prints counts at JVM exit; .verify=true (rigs) asks and compares every one.
 */
public final class ChasmBox {
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.chasmBox.verify");
    static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.chasmBox.metrics");
    public static volatile boolean enabled = Trace.ENABLED && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.chasmBox", "true"));
    /** Questions / not asked / asked because a cell of the chasm is near / because the source is not known / compared / differences. */
    public static final LongAdder BOXES = new LongAdder(), LEFT = new LongAdder(), NEAR = new LongAdder(), OPEN = new LongAdder(), CHECKED = new LongAdder(), WRONG = new LongAdder();
    private static final AtomicInteger COUNT = new AtomicInteger();
    private static final int FIRST = 8, EVERY = 512;
    private static volatile boolean told;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious alexscaves_chasm_map_first: questions " + BOXES.sum() + ", not asked " + LEFT.sum()
                    + ", near a cell of the chasm " + NEAR.sum() + ", source not known " + OPEN.sum() + ", compared " + CHECKED.sum() + ", different " + WRONG.sum() + "; debts settled "
                    + Places.SETTLED.sum() + " with " + Places.LOOKS.sum() + " looks, from the start " + Places.FORWARD.sum() + ", kept " + Trace.KEPT.sum() + ", wrong " + Trace.WRONG.sum()
                    + (VERIFY ? " (verify mode, nothing left out)" : "")), "Bons and Furious chasm box summary"));
        }
    }

    private ChasmBox() {
    }

    /** BiomeSource.getBiomesWithin(x, y, z, radius) for a caller that only looks for the Abyssal Chasm in it. */
    public static Set<Holder<Biome>> around(BiomeSource source, int x, int y, int z, int radius, Climate.Sampler sampler, Supplier<Set<Holder<Biome>>> original) {
        return around(ACBiomeRegistry.ABYSSAL_CHASM, source, x, y, z, radius, sampler, original);
    }

    static Set<Holder<Biome>> around(ResourceKey<Biome> chasm, BiomeSource source, int x, int y, int z, int radius, Climate.Sampler sampler, Supplier<Set<Holder<Biome>>> original) {
        if (!enabled || Places.broken) return original.get();
        if (METRICS) BOXES.increment();
        try {
            Chain chain = Chain.flat(sampler) ? Chain.of(source) : null;
            Routes routes = chain == null ? null : chain.routes();
            if (routes == null || !routes.never(chasm)) {
                if (METRICS) OPEN.increment();
                return original.get();
            }
            int qx = x - radius >> 2, qy = y - radius >> 2, qz = z - radius >> 2;
            Box box = new Box(source, sampler, routes, qx, qy, qz, (x + radius >> 2) - qx + 1, (y + radius >> 2) - qy + 1, (z + radius >> 2) - qz + 1);
            long all = box.columns(chain);
            if (all == Routes.UNKNOWN) {
                if (METRICS) NEAR.increment();
                return original.get();
            }
            if (!told) {
                told = true;
                Trace.LOGGER.info("Bons and Furious: alexscaves_chasm_map_first applies (Alex's Caves' own map is asked first whether the Abyssal Chasm is near a shipwreck or monument){}",
                        VERIFY ? " - verify mode, nothing left out" : "");
            }
            int i = COUNT.getAndIncrement();
            if (VERIFY || i < FIRST || i % EVERY == 0) return compare(chasm, box, all, original);
            if (METRICS) LEFT.increment();
            box.owe(routes.tree, all, 0);
            return Set.of();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** Asks in full: no chasm in the answer, no other climate tree asked, and each of them left at the entry {@link Places} finds. */
    private static Set<Holder<Biome>> compare(ResourceKey<Biome> chasm, Box box, long all, Supplier<Set<Holder<Biome>>> original) throws Throwable {
        for (long b = all; b != 0; b &= b - 1) {
            Trace.Tree t = box.routes.tree[Long.numberOfTrailingZeros(b)];
            Trace.Owed owed = Trace.owed(t);
            if (owed != null && !owed.known) Trace.pay(t, owed);
            box.note(t, 0);
        }
        Set<Holder<Biome>> biomes;
        long asked;
        Trace.Look k = Trace.note();
        try {
            biomes = original.get();
            asked = box.asked(k);
        } finally {
            k.close();
        }
        if (METRICS) CHECKED.increment();
        String wrong = null;
        for (Holder<Biome> h : biomes) if (h.m_203565_(chasm)) wrong = "the Abyssal Chasm is there";
        if (wrong == null && (asked & ~all) != 0) wrong = "another climate tree asked";
        if (wrong == null) wrong = box.check(box.routes.tree, all);
        if (wrong != null) {
            WRONG.increment();
            if (WRONG.sum() <= 20) Trace.LOGGER.error("Bons and Furious: alexscaves_chasm_map_first: {} at quart {} {} {}{}", wrong, box.x, box.y, box.z,
                    VERIFY ? "" : "; it is off for the rest of this run, every cell is asked");
            if (!VERIFY) enabled = false;
        }
        return biomes;
    }

    /** The look-ups of one BiomeSource.getBiomesWithin, in its order: z, then x, then y. */
    private static final class Box extends Places {
        private final Routes routes;
        private final int x, y, z, nx, ny, nz;
        /** By column: the trees its look-ups can ask. */
        private final long[] asks;

        Box(BiomeSource source, Climate.Sampler sampler, Routes routes, int x, int y, int z, int nx, int ny, int nz) {
            super(source, sampler);
            this.routes = routes;
            this.x = x;
            this.y = y;
            this.z = z;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            asks = new long[nx * nz];
        }

        /** All the trees its look-ups can ask; UNKNOWN: a cell of the chasm is near, or a column nothing can be said about. */
        long columns(Chain chain) throws Throwable {
            long all = 0;
            for (int i = 0; i < asks.length; i++) {
                int cx = x + i % nx, cz = z + i / nx;
                if (chain.chasm(cx, cz)) return Routes.UNKNOWN;
                long a = asks[i] = routes.asks(cx, cz);
                if (a == Routes.UNKNOWN) return a;
                all |= a;
            }
            return all;
        }

        @Override
        int count() {
            return asks.length * ny;
        }

        @Override
        long asks(int i) {
            return asks[i / ny];
        }

        @Override
        long bit(Trace.Tree t) {
            return routes.bit(t);
        }

        @Override
        void look(int i) {
            int column = i / ny;
            source.m_203407_(x + column % nx, y + i % ny, z + column / nx, sampler);
        }
    }
}
