package bons.furious.patch.vanilla_chunk_marks;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.SectionPos;

/**
 * Bons and Furious switch vanilla_chunk_load_marks_once (Minecraft 1.21.1, client).
 *
 * When a chunk arrives from the server, the client marks each of its sections for a rebuild up to three times (sky light, block
 * light, section status), and each mark covers the section and its 26 neighbours. The boxes overlap, so the same section is
 * marked up to 27 times within one call on the render thread. A section that is already marked does not change when it is marked
 * again: the renderer drops its cached copy and sets its pending update, and both are already done.
 *
 * With the switch the light marks are left out when the chunk is present (the status loop that follows in the same call marks
 * the same sections), and the status loop collects its sections and marks the 3 x 3 columns around the chunk once at its end, from
 * one below its lowest section to one above its highest: exactly the union of the boxes. Marks from any other packet are untouched.
 * The light marks alone would also reach one section further down and up, outside the world, where no section exists.
 * Runtime flag -Dbons_and_furious.chunkMarks=false; -Dbons_and_furious.chunkMarks.verify=true (rig only) collects every mark
 * the original would set and compares it with what was marked.
 *
 * Ported to 1.21.1: the marks are the same; only the way to the level renderer differs (see the mixin).
 */
public final class ChunkMarks {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.chunkMarks", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.chunkMarks.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.chunkMarks.metrics");
    private static final LongAdder CHUNKS = new LongAdder(), LEFT_OUT = new LongAdder(), MARKED = new LongAdder();
    private static final LongAdder MISSING = new LongAdder(), EXTRA = new LongAdder(), OUTSIDE = new LongAdder();
    private static final LongOpenHashSet EXPECTED = new LongOpenHashSet();   // verify mode, render thread only

    static {
        if (METRICS)
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_chunk_load_marks_once: chunks "
                    + CHUNKS.sum() + ", section marks set " + MARKED.sum() + " instead of " + 27 * LEFT_OUT.sum()
                    + (VERIFY ? ", sections missed " + MISSING.sum() + ", sections marked in excess " + EXTRA.sum() + ", marks outside the world left out "
                            + OUTSIDE.sum() : "")), "Bons and Furious chunk marks"));
    }

    private ChunkMarks() {}

    /** A mark of the section and its 26 neighbours that is not passed on. */
    public static void leftOut(int x, int y, int z) {
        if (!METRICS) return;
        LEFT_OUT.increment();
        if (!VERIFY) return;
        for (int i = x - 1; i <= x + 1; i++)
            for (int j = y - 1; j <= y + 1; j++)
                for (int k = z - 1; k <= z + 1; k++) EXPECTED.add(SectionPos.asLong(i, j, k));
    }

    /** Marks the 3 x 3 columns around the chunk once, sections low - 1 to high + 1. */
    public static void markOnce(LevelRenderer renderer, int chunkX, int low, int high, int chunkZ) {
        for (int x = chunkX - 1; x <= chunkX + 1; x++)
            for (int y = low - 1; y <= high + 1; y++)
                for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
                    renderer.setSectionDirty(x, y, z);
                    if (VERIFY && !EXPECTED.remove(SectionPos.asLong(x, y, z))) EXTRA.increment();
                }
        if (!METRICS) return;
        CHUNKS.increment();
        MARKED.add(9L * (high - low + 3));
        if (!VERIFY) return;
        for (long left : EXPECTED) {
            int y = SectionPos.y(left);
            (y < low - 1 || y > high + 1 ? OUTSIDE : MISSING).increment();
        }
        EXPECTED.clear();
    }
}
