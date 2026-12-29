package bons.furious.patch.distanthorizons_chunk_lod;

import bons.furious.guard.Declared;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.GlobalPalette;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import net.neoforged.neoforge.common.extensions.IBlockStateExtension;

/**
 * Bons and Furious switch distanthorizons_light_source_palette (Distant Horizons 3.3.3, LGPL-3.0; both sides). No Distant Horizons code is carried.
 *
 * To light a chunk, Distant Horizons asks the game for the places of all light sources in it and in the eight chunks around it
 * (ChunkWrapper_neoforge.getWorldBlockLightPosList, ChunkAccess.findBlockLightSources). That search leaves a section out only when no block state of its
 * palette gives light or says that its light changes. In any other section it asks each of the 4,096 blocks for its light at its place, and caves put
 * lava, glow lichen or ores that glow into most sections below the ground.
 *
 * Here the question is asked once per block state: a block that runs NeoForge's own IBlockExtension.getLightEmission answers with the state's own light
 * whatever the place is. A block with an answer of its own (chiselled blocks, copycats, tanks) is still asked at each place. Sections are left out by
 * the same test, and the places come in the same order. When a mod gives BlockState itself another answer, the search is left to the game.
 *
 * Ported to 1.21.1: the game's test for leaving a section out is another one. A block state that says its light changes (hasDynamicLightEmission) keeps
 * its section in, and the others are asked in an empty world at the origin, no longer in the chunk.
 */
public final class LightSources {
    public static final Answers ANSWERS = new Answers("distanthorizons_light_source_palette", "dhLightSources", SectionCells.READY);
    private static final MethodType OF_BLOCK = MethodType.methodType(int.class, BlockState.class, BlockGetter.class, BlockPos.class);
    /** True when BlockState passes the question on to its block, as NeoForge ships it. */
    static final boolean STATES_ASK_BLOCKS = Declared.holder(BlockState.class, "getLightEmission", MethodType.methodType(int.class, BlockGetter.class, BlockPos.class)) == IBlockStateExtension.class;
    /** Blocks that answer with their state's own light at every place. */
    private static final ClassValue<Boolean> SAME_EVERYWHERE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> block) {
            return Declared.holder(block, "getLightEmission", OF_BLOCK) == IBlockExtension.class;
        }
    };
    private static final ThreadLocal<LightSources> MINE = ThreadLocal.withInitial(LightSources::new);

    private final SectionCells cells = new SectionCells();
    private byte[] gives = new byte[64];
    /** The sources found: section index << 12 | place in the section, and the block state there. */
    int count;
    int[] place = new int[256];
    BlockState[] state = new BlockState[256];

    static LightSources mine() {
        return MINE.get();
    }

    /** A chunk whose blocks lie in its own sections and nowhere else. */
    static boolean plain(ChunkAccess chunk) {
        if (chunk == null) return false;
        Class<?> type = chunk.getClass();
        return type == ProtoChunk.class || type == LevelChunk.class && !((LevelChunk) chunk).getLevel().isDebug();
    }

    /** In place of chunk.findBlockLightSources(out). */
    public static void find(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out, Operation<Void> original) {
        if (!ANSWERS.on() || !plain(chunk)) {
            original.call(chunk, out);
            return;
        }
        LightSources mine = MINE.get();
        if (ANSWERS.both()) {
            mine.compare(chunk, out, original);
        } else if (mine.scan(chunk)) {
            ANSWERS.used.increment();
            mine.tell(chunk, out);
        } else {
            ANSWERS.left.increment();
            original.call(chunk, out);
        }
    }

    private void tell(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out) {
        int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ(), y = chunk.getMinSection() << 4;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < this.count; i++) {
            int p = this.place[i];
            out.accept(at.set(x + (p & 15), y + (p >> 8), z + (p >> 4 & 15)), this.state[i]);
        }
    }

    /** Finds the sources; false when this chunk cannot be read this way. */
    boolean scan(ChunkAccess chunk) {
        this.count = 0;
        if (!STATES_ASK_BLOCKS) return false;
        try {
            LevelChunkSection[] sections = chunk.getSections();
            int bottom = chunk.getMinSection();
            if (sections.length != chunk.getMaxSection() - bottom) return false;
            for (int i = 0; i < sections.length; i++) {
                this.cells.open(sections[i]);
                if (this.mayGive() && !this.section(chunk, i, bottom + i << 4)) return false;
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            return false;                   // the original search then meets the same trouble and reports it its own way
        } finally {
            this.cells.close();
        }
    }

    /** The game's test for leaving a section out: does a state of the palette say that its light changes, or give light in an empty world at the origin? */
    private boolean mayGive() {
        Palette<BlockState> palette = this.cells.palette;
        if (palette instanceof GlobalPalette) return true;
        for (int i = 0, n = palette.getSize(); i < n; i++) {
            BlockState s = palette.valueFor(i);
            if (s.hasDynamicLightEmission() || (SAME_EVERYWHERE.get(s.getBlock().getClass()) ? s.getLightEmission() : s.getLightEmission(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) != 0) return true;
        }
        return false;
    }

    private boolean section(ChunkAccess chunk, int index, int bottom) {
        SectionCells cells = this.cells;
        if (!cells.unpack()) return false;
        if (this.gives.length < cells.count) this.gives = new byte[cells.count * 2];
        byte[] gives = this.gives;
        boolean any = false;
        for (int i = 0; i < cells.count; i++) {
            BlockState s = cells.state[i];
            gives[i] = (byte) (!SAME_EVERYWHERE.get(s.getBlock().getClass()) ? 2 : s.getLightEmission() != 0 ? 1 : 0);
            any |= gives[i] != 0;
        }
        if (!any) return true;
        int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        int[] cell = cells.cell;
        for (int k = 0; k < 4096; k++) {
            int n = cell[k];
            if (gives[n] == 0) continue;
            BlockState s = cells.state[n];
            if (gives[n] == 2 && s.getLightEmission(chunk, new BlockPos(x + (k & 15), bottom + (k >> 8), z + (k >> 4 & 15))) == 0) continue;
            if (this.count == this.place.length) {
                this.place = Arrays.copyOf(this.place, this.count * 2);
                this.state = Arrays.copyOf(this.state, this.count * 2);
            }
            this.place[this.count] = index << 12 | k;
            this.state[this.count++] = s;
        }
        return true;
    }

    /** Both ways: the game's own search is what Distant Horizons gets. */
    private void compare(ChunkAccess chunk, BiConsumer<BlockPos, BlockState> out, Operation<Void> original) {
        LightSources game = new LightSources(), again = new LightSources();
        for (int turn = 0; ; turn++) {
            boolean ours = this.scan(chunk);
            game.count = 0;
            int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ(), y = chunk.getMinSection() << 4;
            original.call(chunk, (BiConsumer<BlockPos, BlockState>) (pos, state) -> game.add(pos.getY() - y << 8 | pos.getZ() - z << 4 | pos.getX() - x, state));
            if (!ours) {
                ANSWERS.left.increment();
                break;
            }
            if (this.same(game)) {
                ANSWERS.compared.increment();
                break;
            }
            if (!again.scan(chunk) || !this.same(again)) {
                ANSWERS.moved.increment();
                break;
            }
            if (turn == Answers.AGAIN) {
                ANSWERS.compared.increment();
                ANSWERS.differs("chunk " + chunk.getPos() + ": " + this.count + " light sources instead of " + game.count);
                break;
            }
        }
        game.tell(chunk, out);
    }

    private boolean same(LightSources b) {
        return this.count == b.count && Arrays.equals(this.place, 0, this.count, b.place, 0, b.count) && Arrays.equals(this.state, 0, this.count, b.state, 0, b.count);
    }

    private void add(int at, BlockState s) {
        if (this.count == this.place.length) {
            this.place = Arrays.copyOf(this.place, this.count * 2);
            this.state = Arrays.copyOf(this.state, this.count * 2);
        }
        this.place[this.count] = at;
        this.state[this.count++] = s;
    }
}
