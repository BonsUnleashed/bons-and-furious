package bons.furious.patch.alexscaves_cell_climate;

import bons.pure.terrain.DensityAudit;
import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.slf4j.Logger;

/**
 * Bons and Furious switch alexscaves_cell_climate_memo (Alex's Caves 2.0.2, LGPL-3.0; wherever terrain is generated). SRG:
 * m_183445_ Climate.Sampler.sample.
 *
 * <p>Alex's Caves asks, for every biome lookup inside one of its rare-biome cells (about a tenth of the overworld), whether a
 * cave biome may be there. Its condition samples the climate at the CENTRE of the cell, at the height of the lookup: the
 * same point for every column of the cell, so a chunk's biome fill asks for each of them 16 times. In this pack's overworld
 * generation those samples were 1.3 to 1.5 % of all worker CPU (profiles of 2026-11-22), and each one pushed the sample of the
 * lookup itself out of the one-answer memory of vanilla_climate_sample_repeat, so that the vanilla lookup right after computed
 * it a second time.
 *
 * <p>This helper answers the condition's sample from a table of 512 points per thread, keyed by the full (x, y, z) and the
 * sampler object. A sample is a function of the position alone when the sampler's six density functions are made of known pure
 * types; that is checked once per sampler ({@link DensityAudit}), and a sampler that fails always computes. World generation
 * makes a sampler per chunk (NoiseChunk.cachedClimateSampler), so the table serves 15 of a chunk's 16 questions per height and starts
 * empty for the next chunk, and the check is made once per chunk inside a cell (vanilla_climate_sample_repeat makes its own). The
 * answer is the immutable TargetPoint the sampler returned for that very point. Nothing about y is assumed: the height is part
 * of the key. The sampler is held weakly and a TargetPoint is six numbers, so the table keeps no world alive.
 *
 * <p>-Dbons_and_furious.cellClimate=false computes every sample; .metrics=true counts and prints at JVM exit; .verify=true (rigs)
 * also computes every remembered answer again and counts answers that differ.
 */
public final class CellClimate {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.cellClimate", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.cellClimate.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.cellClimate.metrics");
    public static final LongAdder SERVED = new LongAdder(), COMPUTED = new LongAdder(), REFUSED = new LongAdder(), WRONG = new LongAdder(),
            SAMPLERS = new LongAdder(), AUDITS = new LongAdder();
    private static volatile boolean announced, refusalLogged;
    private static final int SLOTS = 512;

    /** Implemented by Climate.Sampler through the mixin: 0 = not checked yet, 1 = pure types only, 2 = refused. */
    public interface CheckedSampler {
        byte bons$cellCheck();

        void bons$cellCheck(byte state);
    }

    private static final class Table {
        WeakReference<Climate.Sampler> sampler = new WeakReference<>(null);
        boolean allowed;
        final int[] x = new int[SLOTS], y = new int[SLOTS], z = new int[SLOTS];
        final Climate.TargetPoint[] point = new Climate.TargetPoint[SLOTS];

        void take(Climate.Sampler s) {
            Arrays.fill(this.point, null);
            this.allowed = pure(s);
            this.sampler = new WeakReference<>(s);
            if (METRICS) SAMPLERS.increment();
        }
    }

    private static final ThreadLocal<Table> LOCAL = ThreadLocal.withInitial(Table::new);

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious alexscaves_cell_climate_memo: cell centre samples remembered "
                    + SERVED.sum() + ", computed " + COMPUTED.sum() + ", computed because the sampler was refused " + REFUSED.sum()
                    + ", tables started for a sampler " + SAMPLERS.sum() + ", samplers checked here " + AUDITS.sum()
                    + (VERIFY ? ", remembered answers that differ " + WRONG.sum() : "")), "Bons and Furious Alex's Caves cell climate summary"));
        }
    }

    private CellClimate() {
    }

    /** sampler.sample(x, y, z), remembered per thread. */
    public static Climate.TargetPoint sample(Climate.Sampler sampler, int x, int y, int z) {
        if (!enabled) return sampler.m_183445_(x, y, z);
        Table t = LOCAL.get();
        if (!t.sampler.refersTo(sampler)) t.take(sampler);
        if (!t.allowed) {
            if (METRICS) REFUSED.increment();
            return sampler.m_183445_(x, y, z);
        }
        int i = slot(x, y, z);
        Climate.TargetPoint p = t.point[i];
        if (p != null && t.y[i] == y && t.x[i] == x && t.z[i] == z) {
            if (METRICS) served(sampler, x, y, z, p);
            return p;
        }
        if (METRICS) COMPUTED.increment();
        p = sampler.m_183445_(x, y, z);
        t.x[i] = x;
        t.y[i] = y;
        t.z[i] = z;
        t.point[i] = p;
        if (!announced) announce();
        return p;
    }

    /** 256 heights (a 1,024 block high world) for each of two cells, so a chunk between two cells keeps both. */
    static int slot(int x, int y, int z) {
        return (y & 255) | ((x * 0x9E3779B1 + z * 0x85EBCA77) >>> 31) << 8;
    }

    static boolean pure(Climate.Sampler sampler) {
        return (Object) sampler instanceof CheckedSampler && state(sampler) == 1;
    }

    /** 1 = the sampler's functions are made of known pure types, 2 = refused. Checked once per sampler. */
    static byte state(Object sampler) {
        CheckedSampler own = (CheckedSampler) sampler;
        byte state = own.bons$cellCheck();
        if (state != 0) return state;
        if (METRICS) AUDITS.increment();
        String refusal = refusal(sampler);
        state = refusal == null ? (byte) 1 : (byte) 2;
        own.bons$cellCheck(state);
        if (state == 2 && !refusalLogged) {
            refusalLogged = true;
            LOGGER.info("Bons and Furious: alexscaves_cell_climate_memo keeps the original code for climate samplers with {}", refusal);
        }
        return state;
    }

    /** Null when the sampler's six density functions are made of known pure types only, else the reason. */
    static String refusal(Object sampler) {
        try {
            List<Object> functions = new ArrayList<>(6);
            for (Field f : DensityAudit.fields(sampler.getClass())) {
                Object v = f.get(sampler);
                if (v instanceof DensityFunction) functions.add(v);
            }
            return functions.size() == 6 ? DensityAudit.refusal(functions.toArray()) : "unexpected Climate.Sampler layout";
        } catch (Throwable t) {
            return "audit failed: " + t;
        }
    }

    private static void served(Climate.Sampler sampler, int x, int y, int z, Climate.TargetPoint p) {
        SERVED.increment();
        if (!VERIFY) return;
        Climate.TargetPoint fresh = sampler.m_183445_(x, y, z);
        if (!p.equals(fresh)) {
            WRONG.increment();
            LOGGER.error("Bons and Furious: alexscaves_cell_climate_memo remembered {} at {} {} {}, the sampler says {}", p, x, y, z, fresh);
        }
    }

    private static void announce() {
        announced = true;
        LOGGER.info("Bons and Furious: alexscaves_cell_climate_memo applies (the climate at the centre of an Alex's Caves cell is sampled once per height){}",
                VERIFY ? " - verify mode" : "");
    }
}
