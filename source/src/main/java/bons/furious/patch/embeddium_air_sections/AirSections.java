package bons.furious.patch.embeddium_air_sections;

import java.util.concurrent.atomic.LongAdder;

/**
 * Bons and Furious switch embeddium_air_section_fill (Embeddium 1.0.15, client).
 *
 * Before a chunk section is meshed, WorldSlice copies it and its 26 neighbours into 27 arrays of 4,096 block states. For an
 * empty neighbour it writes air into all 4,096 places, also when that array already holds nothing but air from the section
 * meshed before.
 *
 * The switch keeps one flag per array: set after a full air fill, cleared before any other data is copied into the array. A
 * flagged array is not filled again. unpackBlockData is the only code that writes these arrays after the constructor, and
 * each WorldSlice belongs to one builder thread at a time, so a flagged array holds exactly what the fill would write.
 * Runtime flag -Dbons_and_furious.airSections=false; counts with -Dbons_and_furious.airSections.metrics=true (rig only);
 * -Dbons_and_furious.airSections.verify=true also reads every array it does not fill. No Embeddium code is carried.
 *
 * Ported to 1.21.1: the block arrays are copied by the same code; the arrays WorldSlice has gained since (model data, extra light) are not touched.
 */
public final class AirSections {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.airSections", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.airSections.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.airSections.metrics");
    private static final LongAdder KEPT = new LongAdder(), FILLED = new LongAdder(), COPIED = new LongAdder(), WRONG = new LongAdder();

    static {
        if (METRICS)
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious embeddium_air_section_fill: air arrays kept "
                    + KEPT.sum() + ", air arrays filled " + FILLED.sum() + ", block arrays copied " + COPIED.sum()
                    + (VERIFY ? ", kept arrays that were not all air " + WRONG.sum() : "")), "Bons and Furious air sections"));
    }

    private AirSections() {}

    public static void kept(Object[] array, Object air) {
        KEPT.increment();
        if (!VERIFY) return;
        for (Object o : array) {
            if (o != air) {
                WRONG.increment();
                return;
            }
        }
    }

    public static void written(boolean air) {
        (air ? FILLED : COPIED).increment();
    }
}
