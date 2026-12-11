package bons.furious.patch.vanilla_zero_term;

import bons.pure.terrain.DensityAudit;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_density_add_scratch (Minecraft 1.21.1 world generation; both sides, wherever terrain is
 * generated; ported from the Forge 1.20.1 switch: Mojang member names, the logic is unchanged).
 *
 * <p>DensityFunctions$Ap2.fillArray of an addition fills the first argument into the caller's array, allocates a second
 * array of the same length ({@code new double[n]}), fills the second argument into it and adds element by element. A terrain
 * graph has dozens of additions and every one allocates its array on every fill: about a sixth of everything world
 * generation allocates (17 to 20 % in two recordings of this pack).
 *
 * <p>With the switch an addition takes the second array from a small per-thread store, uses it exactly as the new array
 * would have been used, and puts it back: the first argument is filled first, then the second into the borrowed array, then
 * {@code ds[i] = ds[i] + es[i]} for every element, in the same order. The borrowed array has exactly the length the new one
 * would have (fills read the length) and is cleared to zeros before every use, so any implementation, including one that
 * leaves elements untouched or reads the array first, sees what a new array would show. Nested additions take further
 * arrays; an array goes back also when a fill throws. No density value changes.
 *
 * <p>An addition that vanilla_density_zero_term_skip fills the short way (a term multiplied by a constant 0, with a provider
 * that only positions the NoiseChunk) is left to that switch.
 *
 * <p>-Dbons_and_furious.addScratch=false keeps the allocation for one start. .metrics=true prints a summary at exit.
 * .verify=true (verification runs) fills every borrowed array with a marker value instead of zeros and counts the elements
 * a fill left untouched (UNWRITTEN; they are set to zero, as in a new array, before the addition).
 *
 * <p>The allocation shares above were measured on Forge 1.20.1; on 1.21.1 they are not measured.
 *
 * <p>Ported to 1.21.1: DensityFunctions$Ap2.fillArray makes the same calls and field accesses as on 1.20.1 (the 1.1.0+mc1.21.1
 * review of its production bytecode holds for this switch too); Mojang names, nothing else changed.
 */
public final class AddScratch {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.addScratch.verify");
    /** Off while vanilla_density_zero_term_skip verifies: its comparison runs at the end of the original fill. */
    public static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.addScratch", "true")) && !ZeroTerms.VERIFY;
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.addScratch.metrics");
    public static final byte UNDECIDED = 0, OTHER = 1, ADD = 2, ADD_ZERO_TERM = 3;
    public static final LongAdder FILLS = new LongAdder(), ELEMENTS = new LongAdder(), NEW_ARRAYS = new LongAdder(), UNWRITTEN = new LongAdder();
    /** A NaN bit pattern no computation produces: verify mode's marker for "not written". */
    private static final long MARKER_BITS = 0x7ff8_0000_b0f5_0001L;
    private static final double MARKER = Double.longBitsToDouble(MARKER_BITS);
    private static final Field AP2_TYPE;
    private static final ThreadLocal<Store> STORE = ThreadLocal.withInitial(Store::new);
    private static volatile boolean announced;

    static {
        Field type = null;
        try {
            for (Field f : DensityAudit.fields(Class.forName(ZeroTerms.DFS + "Ap2"))) if (f.getName().equals("type")) type = f;
            if (type == null) throw new NoSuchFieldException("type");
        } catch (Throwable t) {
            LOGGER.warn("Bons and Furious: vanilla_density_add_scratch cannot read the density records ({}); the original code runs", t.toString());
        }
        AP2_TYPE = type;
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_density_add_scratch: additions filled with a borrowed array "
                    + FILLS.sum() + ", elements " + ELEMENTS.sum() + ", arrays created " + NEW_ARRAYS.sum()
                    + (VERIFY ? ", elements a fill left unwritten " + UNWRITTEN.sum() : "")), "Bons and Furious add-scratch summary"));
        }
    }

    private AddScratch() {
    }

    /** One thread's free arrays: per length a stack. Few lengths occur (one per kind of fill), so a short table. */
    static final class Store {
        private static final int MAX_LENGTHS = 16, MAX_PER_LENGTH = 64;
        private int[] lengths = new int[4];
        private double[][][] free = new double[4][][];
        private int[] counts = new int[4];
        private int used;

        /** A free array of exactly this length, or null. */
        double[] take(int n) {
            for (int i = 0; i < this.used; i++) {
                if (this.lengths[i] == n) return this.counts[i] > 0 ? this.free[i][--this.counts[i]] : null;
            }
            return null;
        }

        void give(double[] a) {
            int n = a.length, i = 0;
            while (i < this.used && this.lengths[i] != n) i++;
            if (i == this.used) {
                if (this.used == MAX_LENGTHS) return;                  // more lengths than expected: the array is left to the collector
                if (this.used == this.lengths.length) {
                    this.lengths = Arrays.copyOf(this.lengths, this.used * 2);
                    this.free = Arrays.copyOf(this.free, this.used * 2);
                    this.counts = Arrays.copyOf(this.counts, this.used * 2);
                }
                this.lengths[i] = n;
                this.free[i] = new double[4][];
                this.counts[i] = 0;
                this.used++;
            }
            if (this.counts[i] == this.free[i].length) {
                if (this.counts[i] >= MAX_PER_LENGTH) return;
                this.free[i] = Arrays.copyOf(this.free[i], this.counts[i] * 2);
            }
            this.free[i][this.counts[i]++] = a;
        }
    }

    /** What an Ap2 node is: no addition, an addition, or an addition vanilla_density_zero_term_skip may fill. Never throws. */
    public static byte kind(Object ap2, DensityFunction argument1, DensityFunction argument2) {
        try {
            if (AP2_TYPE == null || !"ADD".equals(((Enum<?>) AP2_TYPE.get(ap2)).name())) return OTHER;
        } catch (Throwable t) {
            return OTHER;
        }
        try {
            if (ZeroTerms.zeroTerm(argument2) || ZeroTerms.zeroTerm(argument1)) return ADD_ZERO_TERM;
        } catch (Throwable t) {
            // not a zero term as far as that switch can tell
        }
        return ADD;
    }

    /** True when vanilla_density_zero_term_skip fills this call of a zero-term addition itself. */
    public static boolean zeroTermFills(DensityFunction.ContextProvider cp) {
        return ZeroTerms.ACTIVE && ZeroTerms.positioning(cp);
    }

    /** DensityFunctions$Ap2.fillArray of an addition, with the second array borrowed instead of allocated. */
    public static void fill(double[] ds, DensityFunction.ContextProvider cp, DensityFunction argument1, DensityFunction argument2) {
        argument1.fillArray(ds, cp);
        int n = ds.length;
        Store store = STORE.get();
        double[] es = store.take(n);
        if (es == null) {
            es = new double[n];
            if (METRICS) NEW_ARRAYS.increment();
            if (VERIFY) Arrays.fill(es, MARKER);
        } else {
            Arrays.fill(es, VERIFY ? MARKER : 0.0);
        }
        try {
            argument2.fillArray(es, cp);
            if (VERIFY) {
                int unwritten = 0;
                for (int i = 0; i < n; i++) {
                    if (Double.doubleToRawLongBits(es[i]) == MARKER_BITS) {
                        es[i] = 0.0;
                        unwritten++;
                    }
                }
                if (unwritten != 0) UNWRITTEN.add(unwritten);
            }
            for (int i = 0; i < n; i++) ds[i] += es[i];
        } finally {
            store.give(es);
        }
        if (METRICS) {
            FILLS.increment();
            ELEMENTS.add(n);
        }
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: vanilla_density_add_scratch applies (additions in the terrain graph borrow their second array instead of allocating it){}",
                    VERIFY ? " - verify mode, unwritten elements are counted" : "");
        }
    }
}
