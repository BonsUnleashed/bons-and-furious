package bons.furious.patch.distanthorizons_chunk_lod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.core.generation.DhLightingEngine;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPos;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Bons and Furious switch distanthorizons_block_light_reach (Distant Horizons 3.3.3, LGPL-3.0; both sides). No Distant Horizons code is carried; what is
 * written here follows from what its DhLightingEngine.bakeChunkBlockLighting works out.
 *
 * When a chunk changes, Distant Horizons lights it from the light sources of the 3 x 3 chunks around it. It spreads the light of every source through all
 * nine chunks, keeps the light of the middle one and throws the other eight away. Light loses at least 1 per block, so a light of strength L that is L or
 * more blocks away from the middle chunk ends before it gets there. Here such light is not followed. What is left is spread the same way (strongest
 * first, each block taking max(1, opacity)) in plain arrays, where Distant Horizons goes through a position object, a chunk look-up, a block look-up and
 * two locks for each step.
 *
 * Why the middle chunk's light is the same: a value that cannot reach the middle is at most the distance d to it. A value that can is above d, so it is
 * never held back by one that was left out, neither at that block nor on the way. As in the original, sources outside the middle chunk hold their own
 * light from the start and sources inside it only what reaches them from other blocks.
 *
 * The sources of the other chunks are read the way {@link LightSources} reads them, whether that switch is on or not. Once its reading was found wrong in
 * this run, everything here is left to the original too.
 *
 * One slip of the original is kept by leaving such a chunk to it: it writes the middle chunk's own sources into its light store and clears the store
 * afterwards, but not the store's counts. A section with almost nothing but sources of one strength (thousands of candles) can then count 4,096 blocks of
 * that light too early, and the whole section takes it.
 *
 * Ported to 1.21.1: Distant Horizons' light engine is the same code as in its Forge build; only the names of its wrapper classes differ
 * (ChunkWrapper_neoforge, BlockStateWrapper_neoforge).
 */
public final class BlockLightReach {
    public static final Answers ANSWERS = new Answers("distanthorizons_block_light_reach", "dhBlockLight", SectionCells.READY && WrapperFields.READY);
    private static final ThreadLocal<BlockLightReach> MINE = ThreadLocal.withInitial(BlockLightReach::new);
    private static final byte[] AIR = new byte[4096];
    private static final int KEPT = 512;

    static {
        Arrays.fill(AIR, (byte) 1);
    }

    private final SectionCells cells = new SectionCells();
    /** Blocks whose light is still to be spread, by its strength: y << 12 | z << 6 | x, x and z counted from the corner of the 3 x 3 chunks. */
    private final int[][] stack = new int[16][1024];
    private final int[] top = new int[16];
    /** Per chunk of the 3 x 3 and section: the light so far, and what a block takes from the light that enters it. */
    private byte[][] light = new byte[0][], cost = new byte[0][];
    private final ArrayList<byte[]> dark = new ArrayList<>(), spare = new ArrayList<>();
    private final LevelChunkSection[][] sections = new LevelChunkSection[9][];
    private final int[] low = new int[9], counts = new int[16];
    /** Per section of the middle chunk and strength: how many sources stand there. */
    private int[] own = new int[0];
    private byte[] per = new byte[64];

    private BlockLightReach() {}

    /** In place of engine.bakeChunkBlockLighting(center, near, sky). */
    public static void bake(DhLightingEngine engine, IChunkWrapper center, ArrayList<IChunkWrapper> near, int sky, Operation<Void> original) {
        if (!ANSWERS.on() || !LightSources.ANSWERS.trusted() || center == null || center.getClass() != ChunkWrapper_neoforge.class) {
            original.call(engine, center, near, sky);
            return;
        }
        ChunkWrapper_neoforge mid = (ChunkWrapper_neoforge) center;
        BlockLightReach mine = MINE.get();
        if (ANSWERS.both()) {
            mine.compare(engine, mid, near, sky, original);
            return;
        }
        ChunkLightStorage light = mine.run(mid, near, true);
        if (light == null) {
            ANSWERS.left.increment();
            original.call(engine, center, near, sky);
            return;
        }
        ANSWERS.used.increment();
        mid.setBlockLightStorage(light);
        mid.setIsDhBlockLightCorrect(true);
    }

    /** Both ways: Distant Horizons' own light stays in the chunk. A second look needs new wrappers, because the first light stays in the neighbours'. */
    private void compare(DhLightingEngine engine, ChunkWrapper_neoforge center, ArrayList<IChunkWrapper> around, int sky, Operation<Void> original) {
        ChunkWrapper_neoforge mid = center;
        ArrayList<IChunkWrapper> near = around;
        for (int turn = 0; ; turn++) {
            ChunkLightStorage light = this.run(mid, near, true);
            original.call(engine, mid, near, sky);
            if (light == null) {
                ANSWERS.left.increment();
                return;
            }
            if (same(light, WrapperFields.blockLight(mid))) {
                ANSWERS.compared.increment();
                return;
            }
            ChunkLightStorage again = this.run(mid, near, false);
            if (again == null || !same(light, again)) {
                ANSWERS.moved.increment();
                return;
            }
            if (turn == Answers.AGAIN) {
                ANSWERS.compared.increment();
                ANSWERS.differs("block light of chunk " + center.getChunkPos());
                return;
            }
            mid = null;
            near = new ArrayList<>(around.size());
            for (IChunkWrapper w : around) {
                IChunkWrapper copy = w == null ? null : w.copy();
                if (w == center) mid = (ChunkWrapper_neoforge) copy;
                near.add(copy);
            }
            if (mid == null) return;                                    // cannot be: run() has found the middle chunk among them
        }
    }

    /** Distant Horizons spreads light into chunks without any. Light left there by an earlier use would hold it back; that is left to the original. */
    private static boolean fresh(ChunkWrapper_neoforge mid, ArrayList<IChunkWrapper> near) {
        for (IChunkWrapper w : near) {
            if (w != null && w != mid && (w.getClass() != ChunkWrapper_neoforge.class || WrapperFields.blockLight((ChunkWrapper_neoforge) w) != null)) return false;
        }
        return true;
    }

    private static boolean same(ChunkLightStorage a, ChunkLightStorage b) {
        if (a.minY != b.minY || a.maxY != b.maxY || a.aboveMaxYValue != b.aboveMaxYValue || a.belowMinYValue != b.belowMinYValue) return false;
        for (int i = 0, n = a.maxY - a.minY >> 4; i < n; i++) {
            ChunkLightStorage.LightSection s = a.lightSections == null ? null : a.lightSections[i], t = b.lightSections == null ? null : b.lightSections[i];
            for (int c = 0; c < 256; c++) if (column(s, c) != column(t, c)) return false;
        }
        return true;
    }

    /** The light of 16 blocks above each other, 4 bits each; column = z << 4 | x. */
    static long column(ChunkLightStorage.LightSection s, int column) {
        return s == null ? 0L : s.constantValue >= 0 ? s.constantValue * 0x1111111111111111L : s.data[column];
    }

    private static int far(int r) {
        return r < 16 ? 16 - r : r > 31 ? r - 31 : 0;
    }

    private void push(int x, int y, int z, int level) {
        int n = this.top[level]++;
        if (n == this.stack[level].length) this.stack[level] = Arrays.copyOf(this.stack[level], n * 2);
        this.stack[level][n] = y << 12 | z << 6 | x;
    }

    /** The middle chunk's block light, or null when these chunks cannot be read this way; unused = the others must not have any light yet. */
    private ChunkLightStorage run(ChunkWrapper_neoforge mid, ArrayList<IChunkWrapper> near, boolean unused) {
        ChunkAccess chunk = mid.getChunk();
        if (!LightSources.plain(chunk) || unused && !fresh(mid, near)) return null;
        int min = mid.getInclusiveMinBuildHeight(), height = mid.getExclusiveMaxBuildHeight() - min, count = height >> 4;
        if (count < 1 || (height & 15) != 0 || (min & 15) != 0) return null;
        try {
            if (this.light.length < 9 * count) {
                this.light = new byte[9 * count][];
                this.cost = new byte[9 * count][];
            }
            if (this.own.length < count << 4) this.own = new int[count << 4];
            else Arrays.fill(this.own, 0, count << 4, 0);
            IChunkWrapper[] of = new IChunkWrapper[9];
            int cx = mid.getChunkPos().getX(), cz = mid.getChunkPos().getZ();
            for (IChunkWrapper w : near) {
                if (w == null) continue;
                int dx = w.getChunkPos().getX() - cx, dz = w.getChunkPos().getZ() - cz, c = 4 + dx + 3 * dz;
                if (dx < -1 || dx > 1 || dz < -1 || dz > 1 || of[c] != null) continue;
                if (w.getClass() != ChunkWrapper_neoforge.class) return null;
                ChunkAccess access = ((ChunkWrapper_neoforge) w).getChunk();
                if (!LightSources.plain(access) || access.getMinBuildHeight() != min || access.getMaxBuildHeight() != min + height) return null;
                of[c] = w;
                this.sections[c] = access.getSections();
                if (this.sections[c].length != count) return null;
                this.low[c] = w.getMinNonEmptyHeight() - min;
            }
            if (of[4] != mid) return null;
            ArrayList<DhBlockPos> own = mid.getWorldBlockLightPosList();
            if (!this.ownSources(own, min, count)) return null;
            LightSources found = LightSources.mine();
            for (int c = 0; c < 9; c++) {
                if (of[c] == null || c == 4) continue;
                if (!found.scan(((ChunkWrapper_neoforge) of[c]).getChunk()) || !this.outerSources(found, c, count)) return null;
            }
            if (!this.spread(count, height, WrapperFields.level(mid))) return null;
            return this.result(mid, count, !own.isEmpty());
        } catch (RuntimeException | LinkageError e) {
            return null;                    // the original then meets the same trouble and reports it its own way
        } finally {
            this.clear(count);
        }
    }

    /** The middle chunk's sources: the light of the block that stands there now, as in the original. */
    private boolean ownSources(ArrayList<DhBlockPos> own, int min, int count) {
        SectionCells cells = this.cells;
        int open = -1;
        boolean air = false;
        for (int i = 0, n = own.size(); i < n; i++) {
            DhBlockPos p = own.get(i);
            int x = p.getX() & 15, y = p.getY() - min, z = p.getZ() & 15, s = y >> 4;
            if (s < 0 || s >= count) return false;
            if (s != open) {
                air = this.sections[4][s].hasOnlyAir();
                if (!air) {
                    cells.open(this.sections[4][s]);
                    if (!cells.unpack()) return false;
                }
                open = s;
            }
            int level = air ? 0 : emission(cells.state[cells.cell[(y & 15) << 8 | z << 4 | x]]);
            if (level < 0 || level > 15) return false;
            if (level == 0) continue;
            this.own[s << 4 | level]++;
            this.push(16 + x, y, 16 + z, level);
        }
        return true;
    }

    /** The sources of another chunk whose light can reach the middle one. */
    private boolean outerSources(LightSources found, int c, int count) {
        int cx = c % 3 << 4, cz = c / 3 << 4;
        for (int i = 0; i < found.count; i++) {
            int p = found.place[i], s = p >> 12, k = p & 4095;
            int level = this.sections[c][s].hasOnlyAir() ? 0 : emission(found.state[i]);
            if (level < 0 || level > 15) return false;
            int x = cx + (k & 15), z = cz + (k >> 4 & 15);
            if (level <= far(x) + far(z)) continue;
            this.light(c * count + s)[k] = (byte) level;
            this.push(x, (s << 4) + (k >> 8), z, level);
        }
        return true;
    }

    private static int emission(BlockState s) {
        return s.isAir() ? 0 : s.getLightEmission();
    }

    private byte[] light(int at) {
        byte[] light = this.light[at];
        return light != null ? light : (this.light[at] = this.dark.isEmpty() ? new byte[4096] : this.dark.remove(this.dark.size() - 1));
    }

    private boolean spread(int count, int height, ILevelWrapper level) {
        for (int l = 15; l >= 1; l--) {
            while (this.top[l] > 0) {
                int p = this.stack[l][--this.top[l]], x = p & 63, z = p >> 6 & 63, y = p >> 12;
                for (int d = 0; d < 6; d++) {
                    int nx = x, ny = y, nz = z;
                    switch (d) {
                        case 0 -> ny++;
                        case 1 -> ny--;
                        case 2 -> nx++;
                        case 3 -> nx--;
                        case 4 -> nz++;
                        default -> nz--;
                    }
                    if ((nx | nz) < 0 || nx > 47 || nz > 47) continue;
                    int c = (nx >> 4) + 3 * (nz >> 4);
                    if (this.sections[c] == null || ny < this.low[c] || ny >= height) continue;
                    int at = c * count + (ny >> 4), k = (ny & 15) << 8 | (nz & 15) << 4 | nx & 15;
                    byte[] light = this.light[at];
                    int now = light == null ? 0 : light[k];
                    if (now >= l - 1) continue;
                    byte[] cost = this.cost[at];
                    if (cost == null && (cost = this.cost(this.sections[c][ny >> 4], at, level)) == null) return false;
                    int next = l - cost[k];
                    if (next <= now || next <= far(nx) + far(nz)) continue;
                    if (light == null) light = this.light(at);
                    light[k] = (byte) next;
                    this.push(nx, ny, nz, next);
                }
            }
        }
        return true;
    }

    /** What each block of a section takes from the light entering it; null when it cannot be read this way. */
    private byte[] cost(LevelChunkSection section, int at, ILevelWrapper level) {
        if (section.hasOnlyAir()) return this.cost[at] = AIR;
        SectionCells cells = this.cells;
        cells.open(section);
        if (!cells.unpack()) return null;
        if (this.per.length < cells.count) this.per = new byte[cells.count * 2];
        byte[] per = this.per;
        Arrays.fill(per, 0, cells.count, (byte) 0);
        byte[] cost = this.spare.isEmpty() ? new byte[4096] : this.spare.remove(this.spare.size() - 1);
        int[] cell = cells.cell;
        for (int k = 0; k < 4096; k++) {
            int n = cell[k];
            byte takes = per[n];
            if (takes == 0) per[n] = takes = (byte) Math.max(1, Math.min(127, BlockStateWrapper_neoforge.fromBlockState(cells.state[n], level).getOpacity()));
            cost[k] = takes;
        }
        return this.cost[at] = cost;
    }

    /** Null when the original's store would miscount one of the sections. */
    private ChunkLightStorage result(ChunkWrapper_neoforge mid, int count, boolean listed) {
        ChunkLightStorage out = ChunkLightStorage.createBlockLightStorage(mid);
        ChunkLightStorage.LightSection[] sections = listed ? new ChunkLightStorage.LightSection[count] : null;
        for (int i = 0; i < count; i++) {
            byte[] light = this.light[4 * count + i];
            ChunkLightStorage.LightSection s = light == null ? null : this.section(light);
            if (s == null) continue;
            for (int v = 1; v < 16; v++) {
                int own = this.own[i << 4 | v];
                if (own != 0 && own < 4096 && own + this.counts[v] >= 4096) return null;
            }
            if (sections == null) sections = new ChunkLightStorage.LightSection[count];
            sections[i] = s;
        }
        out.lightSections = sections;
        return out;
    }

    private ChunkLightStorage.LightSection section(byte[] light) {
        int[] counts = this.counts;
        Arrays.fill(counts, 0);
        for (int k = 0; k < 4096; k++) counts[light[k]]++;
        if (counts[0] == 4096) return null;
        ChunkLightStorage.LightSection s = new ChunkLightStorage.LightSection(0);
        for (int v = 0; v < 16; v++) {
            s.counts[v] = (short) counts[v];
            if (counts[v] == 4096) {
                s.constantValue = (byte) v;
                return s;                                               // nothing else has a count, and the others are 0 in a new section except the first
            }
        }
        long[] data = new long[256];
        for (int c = 0; c < 256; c++) {
            long bits = 0;
            for (int y = 15; y >= 0; y--) bits = bits << 4 | light[y << 8 | c];
            data[c] = bits;
        }
        s.data = data;
        s.constantValue = -1;
        return s;
    }

    private void clear(int count) {
        Arrays.fill(this.top, 0);
        Arrays.fill(this.sections, null);
        this.cells.close();
        for (int i = 0, n = Math.min(this.light.length, 9 * count); i < n; i++) {
            byte[] light = this.light[i], cost = this.cost[i];
            if (light != null) {
                this.light[i] = null;
                if (this.dark.size() < KEPT) {
                    Arrays.fill(light, (byte) 0);
                    this.dark.add(light);
                }
            }
            if (cost != null) {
                this.cost[i] = null;
                if (cost != AIR && this.spare.size() < KEPT) this.spare.add(cost);
            }
        }
    }
}
