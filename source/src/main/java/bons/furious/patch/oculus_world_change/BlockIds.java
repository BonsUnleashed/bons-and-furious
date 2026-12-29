package bons.furious.patch.oculus_world_change;

import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.irisshaders.iris.shaderpack.materialmap.BlockEntry;
import net.irisshaders.iris.shaderpack.materialmap.TagEntry;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_block_ids_kept (Iris 1.8.12; client; since 1.1.4).
 * Idea: ours.
 *
 * What Iris does. block.properties of a shader pack gives blocks and block tags numbers. For every new pipeline, so at every change of
 * world, Iris goes through all entries again, looks every block and every tag up, tests every state against the entry's properties, fills
 * a map from block state to number, and then compares that map entry by entry with the one it has. With the blocks of a large modpack that
 * took 0.5 to 0.7 seconds on 1.20.1.
 *
 * What the switch does. The map is a function of the loaded shader pack's two lists, which never change after loading, of the block
 * registry, which is closed before the first world, and of the block tags the second list names. So the map made for these lists is kept
 * and given again while the same list objects ask and those tags hold the same blocks; Iris' comparison then sees the object it already
 * has. Iris' warnings about unknown block properties are logged once per loaded shader pack instead of once per world.
 *
 * Ported to 1.21.1: Iris 1.8.12 makes the map in a pipeline's first frame (Oculus: in its constructor) and lets a shader pack name block
 * tags. Tags belong to the world or the server, so their blocks are compared before a kept map is given again.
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
    private static Int2ObjectMap<List<TagEntry>> fromTags;
    /** What the tags the shader pack names held when the map was made. */
    private static Map<TagKey<Block>, List<Holder<Block>>> held;
    private static Object2IntMap<BlockState> ids;

    private BlockIds() {}

    /** BlockMaterialMapping.createBlockStateIdMap as the pipeline calls it. */
    public static Object2IntMap<BlockState> of(Int2ObjectMap<List<BlockEntry>> entries, Int2ObjectMap<List<TagEntry>> tagEntries, Supplier<Object2IntMap<BlockState>> stock) {
        if (!enabled || entries == null || tagEntries == null) return stock.get();
        Map<TagKey<Block>, List<Holder<Block>>> now = named(tagEntries);
        if (from != entries || fromTags != tagEntries || ids == null || !now.equals(held)) {
            Object2IntMap<BlockState> made = stock.get();
            MADE.incrementAndGet();
            ids = made;
            from = entries;
            fromTags = tagEntries;
            held = now;
            return made;
        }
        long n = REUSED.incrementAndGet();
        if (n == 1) LOGGER.info("Bons and Furious: {} applies ({} block states){}", KEY, ids.size(), VERIFY ? " - verification on" : "");
        if (!VERIFY) return ids;
        Object2IntMap<BlockState> made = stock.get();
        if (!made.equals(ids)) DIFFERENT.incrementAndGet();
        LOGGER.info("Bons and Furious: {} verify: {} maps compared, {} different", KEY, n, DIFFERENT.get());
        return made;
    }

    /** The block tags the shader pack names, with their blocks. BlockMaterialMapping.addTag looks for namespace and path without regard to capitals, as this order of strings does. */
    private static Map<TagKey<Block>, List<Holder<Block>>> named(Int2ObjectMap<List<TagEntry>> tagEntries) {
        if (tagEntries.isEmpty()) return Map.of();
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (List<TagEntry> list : tagEntries.values()) for (TagEntry e : list) names.add(e.id().getNamespace() + ':' + e.id().getName());
        Map<TagKey<Block>, List<Holder<Block>>> out = new HashMap<>();
        try (Stream<Pair<TagKey<Block>, HolderSet.Named<Block>>> all = BuiltInRegistries.BLOCK.getTags()) {
            all.forEach(t -> {
                if (names.contains(t.getFirst().location().toString())) out.put(t.getFirst(), t.getSecond().stream().toList());
            });
        }
        return out;
    }
}
