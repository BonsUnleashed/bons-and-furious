package bons.furious.patch.distanthorizons_texture_reads;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.core.dataObjects.render.textures.BlockTextureRegistry;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;

/**
 * Bons and Furious switch distanthorizons_texture_registry_reads (Distant Horizons 3.3.3 for Minecraft 1.21.1, LGPL-3.0;
 * client only; ported from the Forge switch for Distant Horizons 3.3.2 for Minecraft 1.20.1).
 *
 * <p>With textured LODs on (Distant Horizons' default) every method of its BlockTextureRegistry takes the registry's monitor.
 * The LOD loader threads call getFaceTileIds once per data point of every nearby section they build (up to tens of thousands
 * of calls per section), and the game's render thread calls getTileCount on every Distant Horizons render pass (twice per
 * frame with a shader pack). Nothing slow runs inside the monitor, but the render thread regularly has to wait for it behind
 * the loader threads: in a 90 s flight it waited about 30 times for 10 ms or more (0.8 s in all).
 *
 * <p>With the switch the registry also publishes the two things those calls read (its tile count and its list of face sets),
 * at the end of each of its own critical sections that changes them and still inside it (TextureRegistryPublishMixin), and
 * the two call sites read the published copies instead of entering the monitor. Distant Horizons' write side is untouched:
 * tiles and sets are registered by its own methods under its own monitor and get the same numbers.
 *
 * <p>Why the answers are the same:
 * <ul>
 * <li>Face sets. A set id reaches a reader only after the set was appended and published (through registerBlockState's
 *     return value or the concurrent map it fills afterwards), so the published table holds it; the value is the very
 *     short[6] Distant Horizons stored, which is never changed afterwards. An id of 0 or below answers null as in
 *     getFaceTileIds; a positive id the table does not hold is asked of Distant Horizons' own method.</li>
 * <li>Tile count. It is published before getOrCreateTileId returns the tile's id, so no vertex buffer can name a tile
 *     the count does not cover. A render pass that starts while a loader thread is inside getOrCreateTileId reads the count
 *     from before that tile instead of waiting for it: the result Distant Horizons itself produces when the render thread
 *     gets the monitor first. The tile is uploaded on the next pass, before any buffer that names it can be drawn.</li>
 * <li>clear() (world unload) publishes the reset lists before it returns; a read overlapping it gets the answer from
 *     before or after, the two results Distant Horizons' own calls can have.</li>
 * </ul>
 *
 * <p>-Dbons_and_furious.dhTextureReads=off: Distant Horizons' own calls for one start. =verify (verification runs): both
 * ways, Distant Horizons' answer is used and a published face set that is not the same array is counted and logged.
 * -Dbons_and_furious.dhTextureReads.metrics=true prints the number of reads at exit.
 *
 * <p>The measurements above were taken on Forge 1.20.1; on 1.21.1 they are not measured.
 *
 * <p>Ported to 1.21.1: every guarded method of Distant Horizons 3.3.3 for Minecraft 1.21.1 (BlockTextureRegistry, the atlas's
 * upload and the LOD buffer builder, all in its loader-independent core) has the same fingerprint as in 3.3.2 for 1.20.1;
 * nothing changed. Distant Horizons 3.4 replaced this registry: the switch stands down there.
 */
public final class TextureRegistryReads {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MODE = System.getProperty("bons_and_furious.dhTextureReads", "on");
    public static final boolean OFF = "off".equalsIgnoreCase(MODE) || "false".equalsIgnoreCase(MODE);
    public static final boolean VERIFY = "verify".equalsIgnoreCase(MODE);
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.dhTextureReads.metrics");
    public static final LongAdder FACE_READS = new LongAdder(), FACE_ASKED = new LongAdder(), COUNT_READS = new LongAdder(), COUNT_BEHIND = new LongAdder(),
            WRONG = new LongAdder();
    private static volatile boolean announced;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious distanthorizons_texture_registry_reads: face-set reads "
                    + FACE_READS.sum() + " (asked of Distant Horizons " + FACE_ASKED.sum() + "), tile-count reads " + COUNT_READS.sum()
                    + (VERIFY ? ", tile counts read while a tile was being added " + COUNT_BEHIND.sum() + ", face sets that differ " + WRONG.sum() : "")),
                    "Bons and Furious texture reads summary"));
        }
    }

    private TextureRegistryReads() {
    }

    private static void announce() {
        if (announced) return;
        announced = true;
        LOGGER.info("Bons and Furious: distanthorizons_texture_registry_reads applies (LOD texture lookups read the registry's published copy instead of taking its lock){}",
                VERIFY ? " - verify mode, Distant Horizons' own answers are used" : "");
    }

    /** ColumnRenderBufferBuilder.makeLodRenderData's BlockTextureRegistry.getFaceTileIds(setId). */
    public static short[] faceTileIds(BlockTextureRegistry registry, int setId) {
        if (OFF || !(registry instanceof PublishedTextureRegistry published)) return registry.getFaceTileIds(setId);
        if (!announced) announce();
        if (METRICS) FACE_READS.increment();
        if (setId <= 0) return null;                               // getFaceTileIds' own first test
        short[] ours = published.bons$publishedFaceTileIds(setId);
        if (ours == null || VERIFY) {
            short[] asked = registry.getFaceTileIds(setId);
            if (METRICS) FACE_ASKED.increment();
            if (VERIFY && ours != null && ours != asked) {
                WRONG.increment();
                LOGGER.error("Bons and Furious: distanthorizons_texture_registry_reads verify: set {} is another array in the published table", setId);
            }
            return asked;
        }
        return ours;
    }

    /** AbstractBlockTextureAtlas.uploadPendingTiles' BlockTextureRegistry.getTileCount(). */
    public static int tileCount(BlockTextureRegistry registry) {
        if (OFF || !(registry instanceof PublishedTextureRegistry published)) return registry.getTileCount();
        if (!announced) announce();
        int ours = published.bons$publishedTileCount();
        if (METRICS) COUNT_READS.increment();
        if (VERIFY) {
            int asked = registry.getTileCount();
            if (asked != ours) COUNT_BEHIND.increment();           // a tile was added between the two reads (or the registry was cleared)
            return asked;
        }
        return ours;
    }
}
