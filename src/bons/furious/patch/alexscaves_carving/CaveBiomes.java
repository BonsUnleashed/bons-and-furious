package bons.furious.patch.alexscaves_carving;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.slf4j.Logger;

/**
 * Bons and Furious switch alexscaves_cave_biome_writes_once (Alex's Caves 2.0.2, world generation; both sides).
 *
 * <p>AbstractCaveGenerationStructurePiece.replaceBiomes gives every section below a height a fresh biome container
 * (PalettedContainer.recreate: a container that holds the old one's first palette entry) and writes the cave's biome into all of
 * its 64 cells. It walks down in steps of 8 blocks, so it does each 16 block section twice, and OceanTrenchStructurePiece calls it
 * inside its loop over x: up to 16 times for one chunk. Doing it again changes nothing: the second container starts from the same
 * first palette entry and gets the same 64 cells. With the switch a section index that was just handled is not handled again, and
 * the trench calls it once per chunk piece, at the first x where the original does.
 *
 * <p>-Dbons_and_furious.caveBiomes=false keeps the original; .metrics=true counts; .verify=true (rigs) leaves nothing out and checks
 * that every repeat left all biome containers of the chunk as they were (cells and first palette entry).
 */
public final class CaveBiomes {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.caveBiomes.verify");
    public static final boolean ACTIVE = !VERIFY && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.caveBiomes", "true"));
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.caveBiomes.metrics");
    public static final LongAdder CALLS = new LongAdder(), REPEATED_CALLS = new LongAdder(), SECTIONS = new LongAdder(), REPEATED_SECTIONS = new LongAdder(),
            COMPARED = new LongAdder(), DIFFERENT = new LongAdder();

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious alexscaves_cave_biome_writes_once: trench calls "
                    + CALLS.sum() + ", of them repeats " + REPEATED_CALLS.sum() + "; sections " + SECTIONS.sum() + ", of them repeats " + REPEATED_SECTIONS.sum()
                    + (VERIFY ? "; repeated calls compared " + COMPARED.sum() + ", different " + DIFFERENT.sum() : "")), "Bons and Furious cave biome summary"));
        }
    }

    private CaveBiomes() {
    }

    /** Verify mode: the cells and the first palette entry of every section's biomes in the chunk that holds the position. */
    public static List<Object> snapshot(WorldGenLevel level, BlockPos corner) {
        List<Object> out = new ArrayList<>();
        for (LevelChunkSection s : level.m_46865_(corner).m_7103_()) {
            for (int i = 0; i < 64; i++) out.add(s.m_204433_(i & 3, i >> 2 & 3, i >> 4));
            if (s.m_187996_() instanceof PalettedContainer<?> c) out.add(((Holder<?>) c.m_238334_().m_63087_(0, 0, 0)));
        }
        return out;
    }

    public static void compare(List<Object> before, List<Object> after, BlockPos corner) {
        COMPARED.increment();
        boolean same = before.size() == after.size();
        for (int i = 0; same && i < before.size(); i++) same = before.get(i) == after.get(i);
        if (!same) {
            DIFFERENT.increment();
            LOGGER.error("Bons and Furious: alexscaves_cave_biome_writes_once verify: a repeated biome write changed the chunk at {}", corner);
        }
    }
}