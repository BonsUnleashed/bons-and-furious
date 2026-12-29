package bons.furious.patch.distanthorizons_chunk_lod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.seibel.distanthorizons.api.enums.config.EDhApiWorldCompressionMode;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiWorldGenerationStep;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiChunkProcessingEvent;
import com.seibel.distanthorizons.common.wrappers.block.BiomeWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.core.config.Config;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.dataObjects.transformers.LodDataBuilder;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPos;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import com.seibel.distanthorizons.core.util.objects.DataCorruptedException;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import com.seibel.distanthorizons.coreapi.DependencyInjection.ApiEventInjector;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Bons and Furious switch distanthorizons_chunk_update_snapshot (Distant Horizons 3.3.3, LGPL-3.0; both sides). No Distant Horizons code is carried; what
 * is written here follows from what ChunkWrapper.createDhHeightMaps, IChunkWrapper.getBlockBiomeHashCode and LodDataBuilder.createFromChunk work out.
 *
 * When a chunk changes, Distant Horizons looks for its highest blocks, works out a number from its blocks and biomes to see whether anything changed,
 * and turns it into columns for the distant view. Each step asks for one block after the other through the chunk: a position object, the section, its
 * palette, a map from block states to Distant Horizons' own block objects. Here the chunk's sections are read once into arrays of small numbers, one per
 * kind of block, and the steps work from those: the same questions in the same order, so the same highest blocks, the same number and the same columns.
 *
 * A copy lives only as long as one step of Distant Horizons' queue. A chunk that keeps its blocks elsewhere, a listener for Distant Horizons' event for
 * single blocks, or two different block or biome objects with the same name in one chunk leave the chunk to the original.
 *
 * Ported to 1.21.1: the three steps ask the same questions as in the Forge build; only the names of Distant Horizons' wrapper classes differ
 * (ChunkWrapper_neoforge, BlockStateWrapper_neoforge, BiomeWrapper_neoforge).
 */
public final class ChunkCopy {
    public static final Answers ANSWERS = new Answers("distanthorizons_chunk_update_snapshot", "dhChunkCopy", SectionCells.READY && WrapperFields.READY);
    private static final ThreadLocal<ChunkCopy> MINE = ThreadLocal.withInitial(ChunkCopy::new);
    private static final int SOLID = 1, STOPS_LIGHT = 2, SINGLE = 4, MOST_BLOCKS = 32000, MOST_BIOMES = 127, WIDE = 32;

    /** Something in this chunk does not fit the arrays; it is left to Distant Horizons. */
    private static final class Irregular extends RuntimeException {
        static final Irregular ONE = new Irregular();

        private Irregular() {
            super(null, null, false, false);
        }
    }

    private final SectionCells cells = new SectionCells();
    /** The chunk this copy was taken from; null = there is none. */
    private ChunkWrapper_neoforge wrapper;
    private ILevelWrapper level;
    private LevelChunkSection[] sections;
    /** The build range, and the range of the sections with blocks as the wrapper has it. */
    private int min, max, low, high;
    /** Per section the number of each block (y << 8 | z << 4 | x), null = only air (number 0); per section the biome of each 4 x 4 x 4 blocks. */
    private short[][] blocks = new short[0][], blockStore = new short[0][];
    private byte[][] biomes = new byte[0][], biomeStore = new byte[0][];
    private final Object2IntOpenHashMap<BlockStateWrapper_neoforge> numbers = new Object2IntOpenHashMap<>(256);
    private BlockStateWrapper_neoforge[] block = new BlockStateWrapper_neoforge[256];
    private int[] blockHash = new int[256];
    private byte[] traits = new byte[256];
    private int blockCount;
    private final BiomeWrapper_neoforge[] biome = new BiomeWrapper_neoforge[MOST_BIOMES];
    private final int[] biomeHash = new int[MOST_BIOMES];
    private int biomeCount;
    private short[] number = new short[64];
    private int[] ids = new int[0];
    /** Distant Horizons' own column builder is running for a comparison. */
    private boolean asking;

    private ChunkCopy() {
        this.numbers.defaultReturnValue(-1);
    }

    /** One step of the queue begins or ends: what was read before may no longer be what the chunk holds. */
    public static void newStep() {
        MINE.get().drop();
    }

    private void drop() {
        this.wrapper = null;
        this.level = null;
        this.sections = null;
        Arrays.fill(this.biome, 0, this.biomeCount, null);
        this.biomeCount = 0;
        this.cells.close();
    }

    private static ChunkWrapper_neoforge known(IChunkWrapper w) {
        return ANSWERS.on() && w != null && w.getClass() == ChunkWrapper_neoforge.class ? (ChunkWrapper_neoforge) w : null;
    }

    // the copy

    /** True when this copy is one of that chunk; takes it if need be. */
    private boolean holds(ChunkWrapper_neoforge w) {
        return this.wrapper == w || this.take(w);
    }

    private boolean take(ChunkWrapper_neoforge w) {
        this.drop();
        ChunkAccess chunk = w.getChunk();
        if (!LightSources.plain(chunk)) return false;
        LevelChunkSection[] sections = chunk.getSections();
        int count = sections.length;
        this.min = w.getInclusiveMinBuildHeight();
        this.max = w.getExclusiveMaxBuildHeight();
        if (count == 0 || (this.min & 15) != 0 || this.max - this.min != count << 4) return false;
        this.low = w.getMinNonEmptyHeight();
        this.high = w.getMaxNonEmptyHeight();
        this.level = WrapperFields.level(w);
        this.sections = sections;
        if (this.blocks.length < count) {
            this.blocks = new short[count][];
            this.biomes = new byte[count][];
            this.blockStore = Arrays.copyOf(this.blockStore, count);
            this.biomeStore = Arrays.copyOf(this.biomeStore, count);
        }
        this.numbers.clear();
        this.blockCount = 0;
        this.number(BlockStateWrapper_neoforge.AIR);                                // 0
        for (int i = 0; i < count; i++) {
            this.biomes[i] = null;
            this.blocks[i] = null;
            if (sections[i].hasOnlyAir()) continue;
            this.cells.open(sections[i]);
            if (!this.cells.unpack()) return false;
            this.blocks[i] = this.numbered(i);
        }
        this.cells.close();
        this.wrapper = w;
        return true;
    }

    private short[] numbered(int section) {
        SectionCells cells = this.cells;
        if (this.number.length < cells.count) this.number = new short[cells.count * 2];
        short[] number = this.number;
        Arrays.fill(number, 0, cells.count, (short) -1);
        short[] out = this.blockStore[section];
        if (out == null) this.blockStore[section] = out = new short[4096];
        int[] cell = cells.cell;
        for (int k = 0; k < 4096; k++) {
            int c = cell[k];
            short n = number[c];
            if (n < 0) number[c] = n = (short) this.number(BlockStateWrapper_neoforge.fromBlockState(cells.state[c], this.level));
            out[k] = n;
        }
        return out;
    }

    private int number(BlockStateWrapper_neoforge b) {
        int n = this.numbers.getInt(b);
        if (n >= 0) {
            if (this.block[n] != b) throw Irregular.ONE;
            return n;
        }
        n = this.blockCount++;
        if (n == MOST_BLOCKS) throw Irregular.ONE;
        if (n == this.block.length) {
            this.block = Arrays.copyOf(this.block, n * 2);
            this.blockHash = Arrays.copyOf(this.blockHash, n * 2);
            this.traits = Arrays.copyOf(this.traits, n * 2);
        }
        this.numbers.put(b, n);
        this.block[n] = b;
        this.blockHash[n] = b.hashCode();
        boolean solid = b.isSolid();
        int opacity = b.getOpacity();
        this.traits[n] = (byte) ((solid ? SOLID : 0) | (opacity != 0 ? STOPS_LIGHT : 0) | (!b.isAir() && !solid && !b.isLiquid() && opacity != 16 ? SINGLE : 0));
        return n;
    }

    /** The number of the block at a place of the chunk; the game answers air outside the build range. */
    private int at(int x, int y, int z) {
        if (y < this.min || y >= this.max) return 0;
        short[] b = this.blocks[y - this.min >> 4];
        return b == null ? 0 : b[(y & 15) << 8 | z << 4 | x];
    }

    /** The number of the biome there; the game answers with the nearest one outside the build range. */
    private int biomeAt(int x, int y, int z) {
        int in = Math.max(this.min, Math.min(this.max - 1, y));
        return this.biomes(in - this.min >> 4)[(in & 12) << 2 | z >> 2 << 2 | x >> 2];
    }

    private byte[] biomes(int section) {
        byte[] out = this.biomes[section];
        if (out != null) return out;
        out = this.biomeStore[section];
        if (out == null) this.biomeStore[section] = out = new byte[64];
        LevelChunkSection from = this.sections[section];
        Object last = this;
        byte n = 0;
        for (int k = 0; k < 64; k++) {
            Holder<Biome> h = from.getNoiseBiome(k & 3, k >> 4, k >> 2 & 3);
            if (h != last) {
                last = h;
                n = (byte) this.number(BiomeWrapper_neoforge.getBiomeWrapper(h, this.level));
            }
            out[k] = n;
        }
        return this.biomes[section] = out;
    }

    private int number(BiomeWrapper_neoforge b) {
        for (int i = 0; i < this.biomeCount; i++) if (this.biome[i] == b) return i;
        for (int i = 0; i < this.biomeCount; i++) if (this.biome[i].equals(b)) throw Irregular.ONE;
        if (this.biomeCount == MOST_BIOMES) throw Irregular.ONE;
        this.biome[this.biomeCount] = b;
        this.biomeHash[this.biomeCount] = b.hashCode();
        return this.biomeCount++;
    }

    // the highest blocks

    /** In place of w.createDhHeightMaps(). */
    public static void heightMaps(IChunkWrapper w, Operation<Void> original) {
        ChunkWrapper_neoforge wrapper = known(w);
        if (wrapper == null) {
            original.call(w);
            return;
        }
        ChunkCopy mine = MINE.get();
        if (ANSWERS.both()) {
            mine.compareHeights(wrapper, original);
            return;
        }
        int[][] solid = new int[16][16], blocking = new int[16][16];
        if (mine.heights(wrapper, solid, blocking)) {
            ANSWERS.used.increment();
            WrapperFields.heightMaps(wrapper, solid, blocking);
        } else {
            ANSWERS.left.increment();
            original.call(w);
        }
    }

    private boolean heights(ChunkWrapper_neoforge w, int[][] solid, int[][] blocking) {
        try {
            if (!this.holds(w)) return false;
            int low = this.low;
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int s = low, l = low, c = z << 4 | x;
                    for (int y = this.high; y > low && (s == low || l == low); ) {
                        short[] b = y >= this.max ? null : this.blocks[y - this.min >> 4];
                        if (b == null) {                                         // only air: on with the block under this section
                            y = (y - this.min >> 4 << 4) + this.min - 1;
                            continue;
                        }
                        int t = this.traits[b[(y & 15) << 8 | c]];
                        if (s == low && (t & SOLID) != 0) s = y;
                        if (l == low && (t & STOPS_LIGHT) != 0) l = y;
                        y--;
                    }
                    solid[x][z] = s;
                    blocking[x][z] = l;
                }
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            this.drop();
            return false;
        }
    }

    private void compareHeights(ChunkWrapper_neoforge w, Operation<Void> original) {
        ChunkWrapper_neoforge of = w;
        for (int turn = 0; ; turn++) {
            int[][] solid = new int[16][16], blocking = new int[16][16], solid2 = new int[16][16], blocking2 = new int[16][16];
            boolean ours = this.heights(of, solid, blocking);
            original.call(of);
            if (!ours) {
                ANSWERS.left.increment();
                return;
            }
            if (Arrays.deepEquals(solid, WrapperFields.solid(of)) && Arrays.deepEquals(blocking, WrapperFields.blocking(of))) {
                ANSWERS.compared.increment();
                return;
            }
            this.drop();
            if (!this.heights(of, solid2, blocking2) || !Arrays.deepEquals(solid, solid2) || !Arrays.deepEquals(blocking, blocking2)) {
                ANSWERS.moved.increment();
                return;
            }
            if (turn == Answers.AGAIN) {
                ANSWERS.compared.increment();
                ANSWERS.differs("the highest blocks of chunk " + w.getChunkPos());
                return;
            }
            of = w.copy();
        }
    }

    // the number that tells whether a chunk changed

    /** In place of w.getBlockBiomeHashCode(). */
    public static int hash(IChunkWrapper w, Operation<Integer> original) {
        ChunkWrapper_neoforge wrapper = known(w);
        if (wrapper == null) return original.call(w);
        ChunkCopy mine = MINE.get();
        if (ANSWERS.both()) return mine.compareHash(wrapper, original);
        try {
            if (mine.holds(wrapper)) {
                int hash = mine.hash(wrapper);
                ANSWERS.used.increment();
                return hash;
            }
        } catch (RuntimeException | LinkageError e) {
            mine.drop();
        }
        ANSWERS.left.increment();
        return original.call(w);
    }

    private int hash(ChunkWrapper_neoforge w) {
        int hash = 31;
        int[] blockHash = this.blockHash, biomeHash = this.biomeHash;
        for (int x = 0; x < 16; x += 2) {
            for (int z = 0; z < 16; z += 2) {
                int c = z << 4 | x, q = z >> 2 << 2 | x >> 2;
                for (int y = this.low; y < this.high; ) {
                    int section = y - this.min >> 4, end = Math.min(this.high, this.min + (section + 1 << 4));
                    short[] b = this.blocks[section];
                    byte[] bio = this.biomes(section);
                    for (; y < end; y += 2) {
                        hash = hash * 227 + (b == null ? blockHash[0] : blockHash[b[(y & 15) << 8 | c]]);
                        hash = hash * 701 + biomeHash[bio[(y & 12) << 2 | q]];
                        hash = hash * 137 + y;
                    }
                }
            }
        }
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int l = w.getLightBlockingHeightMapValue(x, z), s = w.getSolidHeightMapValue(x, z);
                hash = hash * 227 + blockHash[this.at(x, l, z)];
                hash = hash * 701 + biomeHash[this.biomeAt(x, l, z)];
                hash = hash * 137 + l;
                if (s != l) {
                    hash = hash * 227 + blockHash[this.at(x, l, z)];             // the original asks for the block at the first height here, too
                    hash = hash * 701 + biomeHash[this.biomeAt(x, s, z)];
                    hash = hash * 137 + s;
                }
            }
        }
        ArrayList<DhBlockPos> lights = w.getWorldBlockLightPosList();
        for (int i = 0, n = lights.size(); i < n; i++) {
            DhBlockPos p = lights.get(i);
            hash = hash * 227 + blockHash[this.at(p.getX() & 15, p.getY(), p.getZ() & 15)];
            hash = hash * 137 + p.getY();
        }
        return hash;
    }

    private int compareHash(ChunkWrapper_neoforge w, Operation<Integer> original) {
        for (int turn = 0; ; turn++) {
            Integer ours = this.tryHash(w);
            int theirs = original.call(w);
            if (ours == null) {
                ANSWERS.left.increment();
                return theirs;
            }
            if (ours == theirs) {
                ANSWERS.compared.increment();
                return theirs;
            }
            this.drop();
            Integer again = this.tryHash(w);
            if (!ours.equals(again)) {
                ANSWERS.moved.increment();
                return theirs;
            }
            if (turn == Answers.AGAIN) {
                ANSWERS.compared.increment();
                ANSWERS.differs("the number for the blocks of chunk " + w.getChunkPos());
                return theirs;
            }
            this.drop();
        }
    }

    private Integer tryHash(ChunkWrapper_neoforge w) {
        try {
            return this.holds(w) ? this.hash(w) : null;
        } catch (RuntimeException | LinkageError e) {
            this.drop();
            return null;
        }
    }

    // the columns for the distant view

    /** In place of LodDataBuilder.createFromChunk(level, w); null = Distant Horizons' own method is to run. */
    public static FullDataSourceV2 columns(ILevelWrapper level, IChunkWrapper w) {
        ChunkWrapper_neoforge wrapper = known(w);
        if (wrapper == null) return null;
        ChunkCopy mine = MINE.get();
        if (mine.asking) return null;
        try {
            if (wrapper.isDhBlockLightingCorrect() && !listened()) {
                if (ANSWERS.both()) return mine.compareColumns(level, wrapper);
                FullDataSourceV2 out = mine.build(wrapper);
                if (out != null) {
                    ANSWERS.used.increment();
                    return out;
                }
            }
            ANSWERS.left.increment();
            return null;
        } finally {
            mine.drop();
        }
    }

    /** Does another mod want to see each single block? Distant Horizons answers with a list of one null when there is nobody. */
    private static boolean listened() {
        for (Object listener : ApiEventInjector.INSTANCE.getAll(DhApiChunkProcessingEvent.class)) if (listener != null) return true;
        return false;
    }

    private FullDataSourceV2 build(ChunkWrapper_neoforge w) {
        FullDataSourceV2 out = null;
        try {
            if (!this.holds(w)) return null;
            w.getDhBlockLight(0, this.min, 0);                                   // the wrapper makes its light stores on the first question
            w.getDhSkyLight(0, this.min, 0);
            ChunkLightStorage blockLight = WrapperFields.blockLight(w), skyLight = WrapperFields.skyLight(w);
            if (blockLight.minY != this.min || blockLight.maxY != this.max || skyLight.minY != this.min || skyLight.maxY != this.max) return null;
            int px = w.getChunkPos().getX(), pz = w.getChunkPos().getZ();
            out = FullDataSourceV2.createEmpty(DhSectionPos.encode((byte) 6, px >> 2, pz >> 2));
            out.isEmpty = false;
            out.applyToParent = true;
            this.columns(w, out, (px & 3) << 4, (pz & 3) << 4, blockLight, skyLight);
            return out;
        } catch (DataCorruptedException | RuntimeException | LinkageError e) {
            if (out != null) out.close();
            this.drop();
            return null;
        }
    }

    private void columns(ChunkWrapper_neoforge w, FullDataSourceV2 out, int toX, int toZ, ChunkLightStorage blockLights, ChunkLightStorage skyLights) throws DataCorruptedException {
        EDhApiWorldCompressionMode mode = (EDhApiWorldCompressionMode) Config.Common.LodBuilding.worldCompression.get();
        int min = this.min, max = this.max, low = this.low;
        if (this.ids.length < this.blockCount * WIDE) this.ids = new int[this.blockCount * WIDE];
        Arrays.fill(this.ids, 0, this.blockCount * WIDE, -1);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                LongArrayList points = out.getColumnAtRelPos(x + toX, z + toZ);
                if (points == null) points = new LongArrayList((max - min) / 4);
                else points.clear();
                int c = z << 4 | x, q = z >> 2 << 2 | x >> 2;
                int now = 0, biomeNow = this.biomeAt(x, max, z), id = this.id(out, now, biomeNow), lastY = max;
                byte block = 0, sky = 15;
                boolean single = false;
                int y = Math.max(w.getLightBlockingHeightMapValue(x, z), w.getSolidHeightMapValue(x, z));
                while (y < max && this.at(x, y, z) != 0) y++;
                if (y == max) y--;                                               // air above the build range, in the top biome: that is where the column starts
                while (y >= low) {
                    int section = y - min >> 4, end = Math.max(low, min + (section << 4));
                    short[] b = this.blocks[section];
                    byte[] bio = this.biomes(section);
                    for (; y >= end; y--) {
                        int n = b == null ? 0 : b[(y & 15) << 8 | c], m = bio[(y & 12) << 2 | q];
                        if (n == now && m == biomeNow && !single) continue;
                        single = (this.traits[now] & SINGLE) != 0;
                        points.add(FullDataPointUtil.encode(id, lastY - y, y + 1 - min, block, sky));
                        now = n;
                        biomeNow = m;
                        id = this.id(out, n, m);
                        block = light(blockLights, y + 1, c);
                        sky = light(skyLights, y + 1, c);
                        lastY = y;
                    }
                }
                points.add(FullDataPointUtil.encode(id, lastY - y, y + 1 - min, block, sky));
                out.setSingleColumn(points, x + toX, z + toZ, EDhApiWorldGenerationStep.LIGHT, mode);
            }
        }
    }

    private static byte light(ChunkLightStorage from, int y, int column) {
        if (y >= from.maxY) return (byte) from.aboveMaxYValue;
        if (from.lightSections == null) return 0;
        return (byte) (BlockLightReach.column(from.lightSections[y - from.minY >> 4], column) >>> ((y & 15) << 2) & 15);
    }

    private int id(FullDataSourceV2 out, int block, int biome) {
        if (biome >= WIDE) return out.mapping.addIfNotPresentAndGetId(this.biome[biome], this.block[block]);
        int k = block * WIDE + biome, id = this.ids[k];
        return id >= 0 ? id : (this.ids[k] = out.mapping.addIfNotPresentAndGetId(this.biome[biome], this.block[block]));
    }

    private FullDataSourceV2 compareColumns(ILevelWrapper level, ChunkWrapper_neoforge w) {
        for (int turn = 0; ; turn++) {
            FullDataSourceV2 ours = this.build(w), again = null, theirs = null;
            boolean give = true;
            try {
                this.asking = true;
                try {
                    theirs = LodDataBuilder.createFromChunk(level, w);
                } finally {
                    this.asking = false;
                }
                if (ours == null || theirs == null) {
                    ANSWERS.left.increment();
                    return theirs;
                }
                if (same(ours, theirs)) {
                    ANSWERS.compared.increment();
                    return theirs;
                }
                this.drop();
                again = this.build(w);
                if (again == null || !same(ours, again)) {
                    ANSWERS.moved.increment();
                    return theirs;
                }
                if (turn == Answers.AGAIN) {
                    ANSWERS.compared.increment();
                    ANSWERS.differs("the columns of chunk " + w.getChunkPos());
                    return theirs;
                }
                give = false;
                this.drop();
            } finally {
                if (ours != null) ours.close();
                if (again != null) again.close();
                if (!give && theirs != null) theirs.close();
            }
        }
    }

    static boolean same(FullDataSourceV2 a, FullDataSourceV2 b) {
        if (a.getPos() != b.getPos() || a.isEmpty != b.isEmpty || a.mapping.size() != b.mapping.size() || !java.util.Objects.equals(a.applyToParent, b.applyToParent)
                || !java.util.Objects.equals(a.applyToChildren, b.applyToChildren) || !java.util.Objects.equals(a.regenerateLeaf, b.regenerateLeaf)
                || !a.columnGenerationSteps.equals(b.columnGenerationSteps) || !a.columnWorldCompressionMode.equals(b.columnWorldCompressionMode)) return false;
        for (int i = 0, n = a.mapping.size(); i < n; i++) {
            if (a.mapping.getBiomeWrapper(i) != b.mapping.getBiomeWrapper(i) || a.mapping.getBlockStateWrapper(i) != b.mapping.getBlockStateWrapper(i)) return false;
        }
        for (int i = 0; i < a.dataPoints.length; i++) {
            LongArrayList p = a.dataPoints[i], q = b.dataPoints[i];
            if (p.size() != q.size() || !Arrays.equals(p.elements(), 0, p.size(), q.elements(), 0, q.size())) return false;
        }
        return true;
    }
}
