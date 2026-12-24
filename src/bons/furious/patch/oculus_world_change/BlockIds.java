package bons.furious.patch.oculus_world_change;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.irisshaders.iris.shaderpack.materialmap.BlockEntry;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_block_ids_kept (Oculus 1.8.0; client; since 1.1.4).
 * Idea: ours.
 *
 * What Oculus does. block.properties of a shader pack gives blocks numbers. For every new pipeline, so at every change of world, Oculus
 * goes through all entries again, looks every block up, tests every state against the entry's properties, fills a map from block state
 * to number, and then compares that map entry by entry with the one it has: 0.5 to 0.7 seconds with this pack's blocks.
 *
 * What the switch does. The map is a function of the loaded shader pack's list, which never changes after loading, and of the block
 * registry, which is closed before the first world. So the map made for a list is kept and given again while the same list object
 * asks; Oculus' comparison then sees the object it already has. Oculus' warnings about unknown block properties are logged once per
 * loaded shader pack instead of once per world.
 *
 * -Dbons_and_furious.shaderBlockIds=false switches it off. -Dbons_and_furious.shaderBlockIds.verify=true (verification runs): the map
 * is made anew every time and compared.
 */
public final class BlockIds {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "oculus_block_ids_kept";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.shaderBlockIds", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.shaderBlockIds.verify");
    public static final AtomicLong MADE = new AtomicLong(), REUSED = new AtomicLong(), DIFFERENT = new AtomicLong();
    // the render thread's
    private static Int2ObjectMap<List<BlockEntry>> from;
    private static Object2IntMap<BlockState> ids;

    private BlockIds() {}

    /** BlockMaterialMapping.createBlockStateIdMap as the pipeline calls it. */
    public static Object2IntMap<BlockState> of(Int2ObjectMap<List<BlockEntry>> entries, Supplier<Object2IntMap<BlockState>> stock) {
        if (!enabled || entries == null) return stock.get();
        if (from != entries || ids == null) {
            Object2IntMap<BlockState> made = stock.get();
            MADE.incrementAndGet();
            ids = made;
            from = entries;
            return made;
        }
        long n = REUSED.incrementAndGet();
        if (n == 1) LOGGER.info("Bons and Furious: {} applies ({} block states){}", KEY, ids.size(), VERIFY ? " - verification on" : "");
        if (!VERIFY) return ids;
        Object2IntMap<BlockState> now = stock.get();
        if (!now.equals(ids)) DIFFERENT.incrementAndGet();
        LOGGER.info("Bons and Furious: {} verify: {} maps compared, {} different", KEY, n, DIFFERENT.get());
        return now;
    }
}
