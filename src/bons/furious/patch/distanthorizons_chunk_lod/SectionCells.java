package bons.furious.patch.distanthorizons_chunk_lod;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.GlobalPalette;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.slf4j.Logger;

/**
 * The blocks of one chunk section, read in one go: cell[y << 8 | z << 4 | x] is a number and state[number] its block state (Minecraft 1.20.1; one object
 * per thread). SRG: m_63019_ LevelChunkSection.getStates, f_188032_ PalettedContainer.data, f_188101_ / f_188102_ Data.storage / palette,
 * m_197970_ BitStorage.unpack, m_62680_ Palette.getSize, m_5795_ Palette.valueFor.
 *
 * The server may write to the section meanwhile. A new block enters the palette first and the storage after it, or both are replaced together, so the
 * storage is read first and the palette second, both from the one Data object the container held at the start. A number the palette does not have yet
 * ends the reading (false), and the chunk is left to Distant Horizons.
 */
final class SectionCells {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MethodHandle DATA, STORAGE, PALETTE;
    static final boolean READY;

    static {
        MethodHandle data = null, storage = null, palette = null;
        boolean ready = false;
        try {
            MethodHandles.Lookup me = MethodHandles.lookup();
            Class<?> holder = Class.forName("net.minecraft.world.level.chunk.PalettedContainer$Data", false, PalettedContainer.class.getClassLoader());
            data = MethodHandles.privateLookupIn(PalettedContainer.class, me).findGetter(PalettedContainer.class, "f_188032_", holder).asType(MethodType.methodType(Object.class, Object.class));
            MethodHandles.Lookup in = MethodHandles.privateLookupIn(holder, me);
            storage = in.findGetter(holder, "f_188101_", BitStorage.class).asType(MethodType.methodType(BitStorage.class, Object.class));
            palette = in.findGetter(holder, "f_188102_", Palette.class).asType(MethodType.methodType(Palette.class, Object.class));
            ready = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.warn("Bons and Furious: a chunk section's palette is not where Minecraft 1.20.1 has it ({})", e.toString());
        }
        DATA = data;
        STORAGE = storage;
        PALETTE = palette;
        READY = ready;
    }

    final int[] cell = new int[4096];
    BlockState[] state = new BlockState[64];
    int count;
    /** The palette the section had when it was opened. */
    Palette<BlockState> palette;
    private Object data;
    private Int2IntOpenHashMap numbers;

    /** Looks at the section's palette only. */
    @SuppressWarnings("unchecked")
    void open(LevelChunkSection section) {
        try {
            this.data = (Object) DATA.invokeExact((Object) section.m_63019_());
            this.palette = (Palette<BlockState>) (Palette<?>) (Palette) PALETTE.invokeExact(this.data);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** Reads the opened section's blocks; false when they cannot be read this way. */
    boolean unpack() {
        BitStorage storage;
        try {
            storage = (BitStorage) STORAGE.invokeExact(this.data);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
        int[] cell = this.cell;
        storage.m_197970_(cell);
        if (this.palette instanceof GlobalPalette) {
            this.renumber();
            return true;
        }
        int size = this.palette.m_62680_();
        if (size > 4096) return false;
        if (this.state.length < size) this.state = new BlockState[Math.max(size, this.state.length * 2)];
        for (int i = 0; i < size; i++) this.state[i] = this.palette.m_5795_(i);
        this.count = size;
        int highest = 0;
        for (int i = 0; i < 4096; i++) highest = Math.max(highest, cell[i]);
        return highest < size;
    }

    /** A section with more than 256 kinds of blocks keeps the game's own numbers, out of hundreds of thousands: numbers from 0 instead. */
    private void renumber() {
        if (this.numbers == null) {
            this.numbers = new Int2IntOpenHashMap(512);
            this.numbers.defaultReturnValue(-1);
        } else {
            this.numbers.clear();
        }
        int[] cell = this.cell;
        int n = 0, last = -1, lastNumber = 0;
        for (int i = 0; i < 4096; i++) {
            int id = cell[i];
            if (id != last) {
                int number = this.numbers.get(id);
                if (number < 0) {
                    number = n++;
                    this.numbers.put(id, number);
                    if (number == this.state.length) this.state = Arrays.copyOf(this.state, number * 2);
                    this.state[number] = this.palette.m_5795_(id);
                }
                last = id;
                lastNumber = number;
            }
            cell[i] = lastNumber;
        }
        this.count = n;
    }

    /** The world's objects are let go, the arrays stay. */
    void close() {
        this.data = null;
        this.palette = null;
    }
}