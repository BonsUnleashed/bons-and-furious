package bons.furious.patch.monsterexpansion_path;

import com.mojang.logging.LogUtils;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.saksolm.monsterexpansion.entity.ai.control.PathfindingCore;
import org.slf4j.Logger;

/**
 * Bons and Furious switch monsterexpansion_path_chunk_copy (Monster Expansion 0.7.6; the server side of both installs).
 * SRG: m_141937_ getMinBuildHeight, m_151558_ getMaxBuildHeight, m_183278_ getSection, m_188008_ hasOnlyAir, m_62982_ getBlockState(x, y, z),
 * m_60734_ getBlock, m_49967_ hasDynamicShape, m_60795_ isAir.
 *
 * <p>For the path finder of one boss (Arborix) the mod copies every chunk that loads on the server: PathfindingCore.CachedChunk.snapshotFrom asks
 * Palette.fromState (passable, solid, fluid, avoid) for each of the 256 blocks of each layer of the whole world height, on a thread of its own, and
 * stores two bits per block for each 16-block section that is not all passable. Its only reader, CachedChunk.getBlockType, answers 4 below y -64 and
 * 0 from y 320 up without looking at the copy.
 *
 * <p>{@link #copy} fills the same map with the same arrays: it leaves out sections that hold only air (every answer is 0, and the mod stores nothing
 * then), leaves out sections outside y -64..319 (nobody can read them), and asks fromState once per block state and chunk. A state's answer can
 * depend on its place only through the collision shape of a block with a dynamic shape (every other state answers from its own shape cache), so those
 * are asked at each position as before. Anything but a plain LevelChunk, and the debug world, whose blocks are not in its sections, keep the original loop.
 *
 * <p>-Dbons_and_furious.monsterPathCopy=false keeps the original loop (the config switch acts at class transformation); .verify=true (rigs) runs the
 * original and compares every section with ours, printing the counts at JVM exit.
 */
public final class PathChunkCopy {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.monsterPathCopy.verify");
    public static final boolean ACTIVE = !VERIFY && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.monsterPathCopy", "true"));
    /** The readable range of the copy: CachedChunk.getBlockType's own limits, y -64 to 319. */
    private static final int FIRST = -64 >> 4, END = 320 >> 4;
    public static final LongAdder CHUNKS = new LongAdder(), SECTIONS = new LongAdder(), WRONG = new LongAdder();

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious monsterexpansion_path_chunk_copy verify: chunks "
                    + CHUNKS.sum() + ", readable sections compared " + SECTIONS.sum() + ", different " + WRONG.sum()), "Bons and Furious path copy summary"));
        }
    }

    private PathChunkCopy() {
    }

    /** True when this copy does the block part of the chunk itself. Called twice per chunk; the answer cannot change in between. */
    public static boolean takes(ChunkAccess chunk) {
        return ACTIVE && plain(chunk);
    }

    private static boolean plain(ChunkAccess chunk) {
        return chunk != null && chunk.getClass() == LevelChunk.class && !((LevelChunk) chunk).m_62953_().m_46659_();
    }

    /** The block part of CachedChunk.snapshotFrom: section number -> 4096 answers of two bits, the first block in the lowest bits. */
    public static void copy(ChunkAccess chunk, Map<Integer, long[]> sections) {
        int bottom = chunk.m_141937_() >> 4, from = Math.max(bottom, FIRST), to = Math.min(chunk.m_151558_() >> 4, END);
        int startX = chunk.m_7697_().m_45604_(), startZ = chunk.m_7697_().m_45605_();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        IdentityHashMap<BlockState, Integer> known = new IdentityHashMap<>();
        BlockState last = null;
        int lastType = 0;
        for (int number = from; number < to; number++) {
            LevelChunkSection section = chunk.m_183278_(number - bottom);
            if (section.m_188008_()) continue;
            long[] data = null;
            for (int y = 0, index = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++, index++) {
                        BlockState state = section.m_62982_(x, y, z);
                        int type;
                        if (state == last) {
                            type = lastType;
                        } else {
                            Integer kept = known.get(state);
                            if (kept != null) {
                                type = kept;
                            } else {
                                type = PathfindingCore.Palette.fromState(state, chunk, pos.m_122178_(startX + x, (number << 4) + y, startZ + z));
                                if (state.m_60734_().m_49967_()) {
                                    if (type != 0) (data == null ? data = new long[128] : data)[index >>> 5] |= (long) (type & 3) << ((index & 31) << 1);
                                    continue;
                                }
                                known.put(state, type);
                            }
                            last = state;
                            lastType = type;
                        }
                        if (type != 0) (data == null ? data = new long[128] : data)[index >>> 5] |= (long) (type & 3) << ((index & 31) << 1);
                    }
                }
            }
            if (data != null) sections.put(number, data);
        }
    }

    /** Verify mode, after the original loop: every section somebody can read must equal ours. */
    public static void verify(ChunkAccess chunk, Map<Integer, long[]> original) {
        if (!VERIFY || !plain(chunk)) return;
        Map<Integer, long[]> ours = new HashMap<>();
        copy(chunk, ours);
        CHUNKS.increment();
        for (int number = FIRST; number < END; number++) {
            SECTIONS.increment();
            if (Arrays.equals(original.get(number), ours.get(number))) continue;
            // the server may have changed a block between the two copies: only a difference that stays is one
            Map<Integer, long[]> again = new HashMap<>();
            copy(chunk, again);
            if (Arrays.equals(again.get(number), ours.get(number))) {
                WRONG.increment();
                LOGGER.error("Bons and Furious: monsterexpansion_path_chunk_copy differs in chunk {} section {}", chunk.m_7697_(), number);
            }
        }
    }
}
