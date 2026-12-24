package bons.furious.patch.alexscaves_carving;

import com.github.alexmodguy.alexscaves.server.misc.ACSimplexNoise;
import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;

/**
 * Bons and Furious switch alexscaves_cave_noise_memo (Alex's Caves 2.0.2, world generation; both sides).
 *
 * <p>The cave shapes (ocean trench, candy cavity, forlorn canyon, primordial, toxic, magnetic) ask ACMath.sampleNoise2D and
 * sampleNoise3D for every block they look at, and most of those questions do not contain the block's height: the 2D ones never
 * do, and the 3D ones mostly pass 0 (or the height divided by 10) for y. So one column of up to a few hundred blocks asks the same
 * question again for each block, and its wall and floor passes ask it again. The answer is a pure function of the numbers
 * passed: ACSimplexNoise.noise reads only its fixed permutation and gradient tables.
 *
 * <p>Each thread keeps the last answer for a column and noise (block x, block z and sample rate choose the slot; the slot
 * holds the exact x, y, z and rate bits it was computed for). The same four numbers give the remembered double, anything else
 * is computed by Alex's Caves' own function and replaces the slot. Results are the same bits. A thread's tables take 24 KB and
 * hold only numbers.
 *
 * <p>The magnetic cave (FerrocaveStructurePiece) puts the real height into every question, so nothing it asks comes back. After
 * MISSES 3D questions in a row without one remembered answer the 3D table rests for REST questions: they go straight to the
 * original function.
 *
 * <p>A thread finds its table in NEAR by its number. The table names its owner, and only that thread goes on with it; a thread
 * whose slot belongs to another living thread asks the ThreadLocal instead. The slots are weak: a finished thread and its
 * table are not kept. (Asking the ThreadLocal every time cost about 5 % of all world generation CPU in an Abyssal Chasm: the
 * pack's worker threads carry many thread locals, 2026-12-23.)
 *
 * <p>-Dbons_and_furious.caveNoise=false keeps the original; .metrics=true counts; .verify=true (rigs) also computes every
 * remembered answer again and compares the bits.
 */
public final class ColumnNoise {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.caveNoise", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.caveNoise.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.caveNoise.metrics");
    static final int BITS = 9, SIZE = 1 << BITS, MISSES = 2 * SIZE, REST = 16 * SIZE;
    /** A NaN pattern no sample rate has: marks a slot that holds nothing yet (a rate with these bits is never remembered). */
    static final int EMPTY = 0x7FA00B0F;
    private static final Queue<ColumnNoise> ALL = new ConcurrentLinkedQueue<>();
    private static final ThreadLocal<ColumnNoise> LOCAL = ThreadLocal.withInitial(ColumnNoise::new);
    /** Shortcuts to the threads' tables, the first thread keeps a slot. No lock: whatever a race shows, only the owner goes on with a table. */
    @SuppressWarnings("unchecked")
    private static final WeakReference<ColumnNoise>[] NEAR = new WeakReference[64];

    private final Thread owner = Thread.currentThread();
    private final WeakReference<ColumnNoise> self = new WeakReference<>(this);

    private final int[] key2 = new int[SIZE * 3], key3 = new int[SIZE * 4];
    private final double[] value2 = new double[SIZE], value3 = new double[SIZE];
    private int missed3, rest3;
    private long asked2, kept2, asked3, kept3, wrong;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious alexscaves_cave_noise_memo: " + summary()),
                    "Bons and Furious cave noise summary"));
        }
    }

    ColumnNoise() {
        Arrays.fill(this.key2, EMPTY);
        Arrays.fill(this.key3, EMPTY);
        if (METRICS) ALL.add(this);
    }

    public static String summary() {
        long a2 = 0, k2 = 0, a3 = 0, k3 = 0, w = 0;
        for (ColumnNoise c : ALL) {
            a2 += c.asked2;
            k2 += c.kept2;
            a3 += c.asked3;
            k3 += c.kept3;
            w += c.wrong;
        }
        return "2D asked " + a2 + ", remembered " + k2 + "; 3D asked " + a3 + ", remembered " + k3 + (VERIFY ? "; computed again and different " + w : "");
    }

    private static ColumnNoise mine() {
        Thread t = Thread.currentThread();
        int i = (int) t.getId() & 63;
        WeakReference<ColumnNoise> near = NEAR[i];
        ColumnNoise c = near == null ? null : near.get();
        if (c != null && c.owner == t) return c;
        ColumnNoise own = LOCAL.get();
        if (c == null) NEAR[i] = own.self;
        return own;
    }

    private static int slot(int x, int z, int rate) {
        return (x * 0x9E3779B1 + z * 0x85EBCA6B + rate * 0xC2B2AE35) >>> (32 - BITS);
    }

    /** ACSimplexNoise.noise(nx, nz), the arguments sampleNoise2D made from (x, z, rate). */
    public static double noise2(double nx, double nz, int x, int z, float rate) {
        int r = Float.floatToRawIntBits(rate);
        if (!ACTIVE || r == EMPTY) return ACSimplexNoise.noise(nx, nz);
        ColumnNoise c = mine();
        int s = slot(x, z, r), k = s * 3;
        int[] key = c.key2;
        if (METRICS) c.asked2++;
        if (key[k] == x && key[k + 1] == z && key[k + 2] == r) {
            double v = c.value2[s];
            if (METRICS) c.kept2++;
            if (VERIFY) c.check(v, ACSimplexNoise.noise(nx, nz), x, 0, z, rate);
            return v;
        }
        double v = ACSimplexNoise.noise(nx, nz);
        key[k] = x;
        key[k + 1] = z;
        key[k + 2] = r;
        c.value2[s] = v;
        return v;
    }

    /** ACSimplexNoise.noise(nx, ny, nz), the arguments sampleNoise3D made from (x, y, z, rate). */
    public static double noise3(double nx, double ny, double nz, int x, int y, int z, float rate) {
        int r = Float.floatToRawIntBits(rate);
        if (!ACTIVE || r == EMPTY) return ACSimplexNoise.noise(nx, ny, nz);
        ColumnNoise c = mine();
        if (METRICS) c.asked3++;
        if (c.rest3 > 0) {
            c.rest3--;
            return ACSimplexNoise.noise(nx, ny, nz);
        }
        int s = slot(x, z, r), k = s * 4;
        int[] key = c.key3;
        if (key[k] == x && key[k + 1] == y && key[k + 2] == z && key[k + 3] == r) {
            double v = c.value3[s];
            c.missed3 = 0;
            if (METRICS) c.kept3++;
            if (VERIFY) c.check(v, ACSimplexNoise.noise(nx, ny, nz), x, y, z, rate);
            return v;
        }
        double v = ACSimplexNoise.noise(nx, ny, nz);
        key[k] = x;
        key[k + 1] = y;
        key[k + 2] = z;
        key[k + 3] = r;
        c.value3[s] = v;
        if (++c.missed3 == MISSES) {
            c.missed3 = 0;
            c.rest3 = REST;
        }
        return v;
    }

    private void check(double kept, double again, int x, int y, int z, float rate) {
        if (Double.doubleToRawLongBits(kept) != Double.doubleToRawLongBits(again) && this.wrong++ == 0) {
            LOGGER.error("Bons and Furious: alexscaves_cave_noise_memo verify: {} remembered, {} computed at {} {} {} rate {}", kept, again, x, y, z, rate);
        }
    }
}