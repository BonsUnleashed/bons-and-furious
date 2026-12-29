package bons.furious.patch.distanthorizons_chunk_lod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import com.seibel.distanthorizons.core.dataObjects.BlockBiomeWrapperPair;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.enums.EDhDirection;
import com.seibel.distanthorizons.core.pos.DhSectionPos;
import com.seibel.distanthorizons.core.sql.dto.FullDataSourceV2DTO;
import com.seibel.distanthorizons.core.sql.dto.util.FullDataMinMaxPosUtil;
import com.seibel.distanthorizons.core.util.FullDataPointUtil;
import com.seibel.distanthorizons.core.util.objects.DataCorruptedException;
import com.seibel.distanthorizons.core.util.objects.dataStreams.DhDataInputStream;
import com.seibel.distanthorizons.core.util.objects.dataStreams.PooledZstdDecompressor;
import com.seibel.distanthorizons.core.util.objects.pooling.PhantomArrayList.PhantomArrayListCheckout;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Bons and Furious switch distanthorizons_saved_lod_direct_read (Distant Horizons 3.3.3, LGPL-3.0; both sides). No Distant Horizons code is carried; what
 * is written here follows from its storage format 2.
 *
 * A saved section of the distant view is unpacked into bytes, and Distant Horizons reads those one at a time through a data stream, going over the
 * section's columns five times and setting one field of each data point per pass. Here the same five passes read the unpacked bytes directly and build
 * each point in place.
 *
 * After the points comes the section's list of blocks and biomes, as text. Each entry was cut into characters, split into its two names, and each name
 * looked up to get the block and the biome. The same few thousand entries come back in every section. Here an entry seen before is known by its bytes.
 * One that is new is read by Distant Horizons itself, and it is only remembered when the block and biome it gave spell the same text: an entry of a
 * removed mod goes the original way each time. Everything is forgotten when Distant Horizons changes its world.
 *
 * Anything unusual (another compression, a number or length that does not fit, text or points past the end) leaves the section to the original, which
 * then reads it from the start and reports the trouble in its own way.
 *
 * Ported to 1.21.1: nothing differs here, Distant Horizons saves and reads its sections with the same code as in its Forge build.
 */
public final class SavedSections {
    private static final MethodHandle PAIRS;
    public static final Answers ANSWERS;
    private static final VarHandle EIGHT = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final int FIRST_SIZE = 1 << 12, MOST = 1 << 17;

    static {
        MethodHandle pairs = null;
        try {
            pairs = MethodHandles.privateLookupIn(FullDataPointIdMap.class, MethodHandles.lookup()).findGetter(FullDataPointIdMap.class, "blockBiomePairList", ArrayList.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LogUtils.getLogger().warn("Bons and Furious: Distant Horizons' list of blocks and biomes is not the one of 3.3.3 ({})", e.toString());
        }
        PAIRS = pairs;
        ANSWERS = new Answers("distanthorizons_saved_lod_direct_read", "dhSavedLod", pairs != null);
    }

    /** A number in a shape the writer never makes. */
    private static final class Irregular extends RuntimeException {
        static final Irregular ONE = new Irregular();

        private Irregular() {
            super(null, null, false, false);
        }
    }

    /** The unpacked bytes and the place of the next one. Reading past the array throws, past the end is checked after the passes. */
    private static final class Bytes {
        final byte[] in;
        int p;

        Bytes(byte[] in) {
            this.in = in;
        }

        int varint() {
            int v = this.in[this.p++];
            return v >= 0 ? v : this.more(v & 127);
        }

        private int more(int v) {
            for (int shift = 7; shift < 32; shift += 7) {
                int b = this.in[this.p++];
                v |= (b & 127) << shift;
                if (b >= 0) return v;
            }
            throw Irregular.ONE;
        }
    }

    private SavedSections() {}

    // the points

    /** In place of FullDataSourceV2DTO.readBlobToDataSourceDataArrayV2(blob, out, direction, mode). */
    public static void columns(ByteArrayList blob, LongArrayList[] out, EDhDirection direction, EDhApiDataCompressionMode mode, Operation<Void> original) {
        if (!ANSWERS.on() || mode != EDhApiDataCompressionMode.Z_STD_BLOCK || FullDataPointUtil.RUN_VALIDATION) {
            original.call(blob, out, direction, mode);
        } else if (Answers.VERIFY) {
            original.call(blob, out, direction, mode);
            verify(blob, out, direction);
        } else if (points(blob, out, direction)) {
            ANSWERS.used.increment();
        } else {
            ANSWERS.left.increment();
            original.call(blob, out, direction, mode);
        }
    }

    private static boolean points(ByteArrayList blob, LongArrayList[] out, EDhDirection direction) {
        int x0 = 1, x1 = 63, z0 = 1, z1 = 63;
        if (direction != null) {
            long box = FullDataMinMaxPosUtil.getEncodedMinMaxPos(direction);
            x0 = FullDataMinMaxPosUtil.getAdjMinX(box);
            x1 = FullDataMinMaxPosUtil.getAdjMaxX(box);
            z0 = FullDataMinMaxPosUtil.getAdjMinZ(box);
            z1 = FullDataMinMaxPosUtil.getAdjMaxZ(box);
        }
        try (PhantomArrayListCheckout checkout = FullDataSourceV2DTO.ARRAY_LIST_POOL.checkoutByteArrays(1)) {
            ByteArrayList raw = PooledZstdDecompressor.decompressFrame(blob.toByteArray(), checkout);
            return points(new Bytes(raw.elements()), raw.size(), out, x0, x1, z0, z1);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static boolean points(Bytes in, int end, LongArrayList[] out, int x0, int x1, int z0, int z1) {
        int total = 0;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                int size = in.varint();
                if (size < 0 || size > end || (total += size) > end) return false;
                out[x << 6 | z].size(size);
            }
        }
        // block and biome number; the two flags wait in the bits of the light: 1 = the bottom is not where the last height puts it, 2 = there is light
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                LongArrayList column = out[x << 6 | z];
                long[] point = column.elements();
                for (int i = 0, n = column.size(); i < n; i++) {
                    int v = in.varint();
                    point[i] = v >> 2 & 0x7FFFFFFFL | (long) (v & 3) << 60;
                }
            }
        }
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                LongArrayList column = out[x << 6 | z];
                long[] point = column.elements();
                for (int i = 0, n = column.size(); i < n; i++) {
                    int height = in.varint();
                    if ((height & ~4095) != 0) return false;
                    point[i] |= (long) height << 32;
                }
            }
        }
        int bottom = 0;
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                LongArrayList column = out[x << 6 | z];
                long[] point = column.elements();
                for (int i = 0, n = column.size(); i < n; i++) {
                    long p = point[i];
                    bottom -= (int) (p >>> 32) & 4095;
                    if ((p >>> 60 & 1L) != 0) {
                        int v = in.varint();
                        bottom += v >>> 1 ^ -(v & 1);
                    }
                    if ((bottom & ~4095) != 0) return false;
                    point[i] = p | (long) bottom << 44;
                }
            }
        }
        for (int x = x0; x < x1; x++) {
            for (int z = z0; z < z1; z++) {
                LongArrayList column = out[x << 6 | z];
                long[] point = column.elements();
                for (int i = 0, n = column.size(); i < n; i++) {
                    long p = point[i];
                    point[i] = p & 0x00FFFFFFFFFFFFFFL | ((p >>> 61 & 1L) != 0 ? (long) in.in[in.p++] << 56 : 0L);
                }
            }
        }
        return in.p <= end;
    }

    private static void verify(ByteArrayList blob, LongArrayList[] theirs, EDhDirection direction) {
        LongArrayList[] ours = new LongArrayList[theirs.length];
        for (int i = 0; i < ours.length; i++) ours[i] = new LongArrayList(new long[] {-1L});
        if (!points(blob, ours, direction)) {
            ANSWERS.left.increment();
            return;
        }
        ANSWERS.compared.increment();
        for (int i = 0; i < ours.length; i++) {
            boolean outside = ours[i].size() == 1 && ours[i].getLong(0) == -1L;
            if (!outside && !ours[i].equals(theirs[i])) {
                ANSWERS.differs("saved points, column " + i + (direction == null ? "" : " " + direction));
                return;
            }
        }
    }

    // the blocks and biomes

    /** One entry of such a list and what Distant Horizons made of it. */
    private static final class Known {
        final byte[] text;
        final int hash;
        final BlockBiomeWrapperPair pair;

        Known(byte[] text, int hash, BlockBiomeWrapperPair pair) {
            this.text = text;
            this.hash = hash;
            this.pair = pair;
        }
    }

    private static final Object LOCK = new Object();
    /** Open addressing, at most half full. Written under the lock, read without it: a reader that misses a new entry reads the text once more. */
    private static volatile Known[] table = new Known[FIRST_SIZE];
    private static int size;
    /** Counts the times everything was forgotten: an entry read before that must not come in after it. */
    private static volatile int age;

    /** Distant Horizons changes its world: its blocks and biomes may be other ones now. */
    public static void forget() {
        synchronized (LOCK) {
            age++;
            table = new Known[FIRST_SIZE];
            size = 0;
        }
    }

    /** In place of FullDataSourceV2DTO.readBlobToDataMapping(map, blob, pos, level, mode). */
    public static void entries(FullDataPointIdMap map, ByteArrayList blob, long pos, ILevelWrapper level, EDhApiDataCompressionMode mode, Operation<Void> original) throws InterruptedException {
        if (!ANSWERS.on() || mode != EDhApiDataCompressionMode.Z_STD_BLOCK) {
            original.call(map, blob, pos, level, mode);
            return;
        }
        if (Answers.VERIFY) original.call(map, blob, pos, level, mode);
        ArrayList<BlockBiomeWrapperPair> found = pairs(blob, pos, level);
        if (Answers.VERIFY) {
            if (found == null) {
                ANSWERS.left.increment();
            } else if (same(map, found)) {
                ANSWERS.compared.increment();
            } else {
                // Distant Horizons gives a name it cannot read one stand-in the first time and another one from then on: ours was the second reading
                FullDataPointIdMap again = new FullDataPointIdMap(pos);
                original.call(again, blob, pos, level, mode);
                if (same(again, found)) {
                    ANSWERS.moved.increment();
                } else {
                    ANSWERS.compared.increment();
                    ANSWERS.differs("saved blocks and biomes, section " + DhSectionPos.toString(pos));
                }
            }
        } else if (found != null) {
            ANSWERS.used.increment();
            map.clear(pos);
            list(map).addAll(found);
        } else {
            ANSWERS.left.increment();
            original.call(map, blob, pos, level, mode);
        }
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<BlockBiomeWrapperPair> list(FullDataPointIdMap map) {
        try {
            return (ArrayList<BlockBiomeWrapperPair>) (ArrayList<?>) (ArrayList) PAIRS.invokeExact(map);
        } catch (Throwable t) {
            throw WrapperFields.sneak(t);
        }
    }

    /** The section's list, or null when it is left to the original. */
    private static ArrayList<BlockBiomeWrapperPair> pairs(ByteArrayList blob, long pos, ILevelWrapper level) throws InterruptedException {
        try (PhantomArrayListCheckout checkout = FullDataSourceV2DTO.ARRAY_LIST_POOL.checkoutByteArrays(1)) {
            ByteArrayList raw = PooledZstdDecompressor.decompressFrame(blob.toByteArray(), checkout);
            byte[] in = raw.elements();
            int end = raw.size();
            if (end < 4) return null;
            int count = (in[0] & 255) << 24 | (in[1] & 255) << 16 | (in[2] & 255) << 8 | in[3] & 255, p = 4;
            if (count < 0 || count > end / 2) return null;
            ArrayList<BlockBiomeWrapperPair> found = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                if (Thread.interrupted()) throw new InterruptedException("[" + FullDataPointIdMap.class.getSimpleName() + "] deserializing interrupted.");
                if (p + 2 > end) return null;
                int to = p + 2 + ((in[p] & 255) << 8 | in[p + 1] & 255);
                if (to > end) return null;
                found.add(pair(in, p + 2, to, pos, level));
                p = to;
            }
            return found;
        } catch (IOException | DataCorruptedException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static int hash(byte[] in, int from, int to) {
        int h = to - from, p = from;
        for (; p + 8 <= to; p += 8) {
            long w = (long) EIGHT.get(in, p);
            h = (h ^ (int) w) * 0x9E3779B1 + (int) (w >>> 32) * 0x85EBCA77 ^ h >>> 15;
        }
        for (; p < to; p++) h = 31 * h + in[p];
        return h ^ h >>> 16;
    }

    private static BlockBiomeWrapperPair pair(byte[] in, int from, int to, long pos, ILevelWrapper level) throws IOException, InterruptedException, DataCorruptedException {
        Known[] table = SavedSections.table;
        int hash = hash(in, from, to), mask = table.length - 1;
        for (int i = hash & mask; ; i = i + 1 & mask) {
            Known k = table[i];
            if (k == null) break;
            if (k.hash == hash && Arrays.equals(k.text, 0, k.text.length, in, from, to)) return k.pair;
        }
        // not seen before: a list with this one entry, read by Distant Horizons
        int before = age, length = to - from;
        byte[] one = new byte[6 + length];
        one[3] = 1;
        one[4] = (byte) (length >> 8);
        one[5] = (byte) length;
        System.arraycopy(in, from, one, 6, length);
        FullDataPointIdMap map = new FullDataPointIdMap(pos);
        try (DhDataInputStream stream = DhDataInputStream.create(one, EDhApiDataCompressionMode.UNCOMPRESSED, null)) {
            FullDataPointIdMap.deserialize(map, stream, pos, level);
        }
        BlockBiomeWrapperPair pair = list(map).get(0);
        if (spells(pair, in, from, to)) remember(new Known(Arrays.copyOfRange(in, from, to), hash, pair), before);
        return pair;
    }

    private static boolean spells(BlockBiomeWrapperPair pair, byte[] in, int from, int to) {
        String text = pair.biome.getSerialString() + FullDataPointIdMap.BLOCK_STATE_SEPARATOR_STRING + pair.blockState.getSerialString();
        if (text.length() != to - from) return false;
        for (int i = from; i < to; i++) if (text.charAt(i - from) != (in[i] & 255)) return false;
        return true;
    }

    private static void remember(Known k, int before) {
        synchronized (LOCK) {
            if (before != age || size == MOST) return;
            Known[] now = table;
            if ((size + 1) * 2 > now.length) {
                Known[] bigger = new Known[now.length * 2];
                for (Known e : now) if (e != null) put(bigger, e);
                now = bigger;
            }
            if (put(now, k)) size++;
            table = now;
        }
    }

    private static boolean put(Known[] table, Known k) {
        int mask = table.length - 1;
        for (int i = k.hash & mask; ; i = i + 1 & mask) {
            Known e = table[i];
            if (e == null) {
                table[i] = k;
                return true;
            }
            if (e.hash == k.hash && Arrays.equals(e.text, k.text)) return false;
        }
    }

    private static boolean same(FullDataPointIdMap map, ArrayList<BlockBiomeWrapperPair> found) {
        boolean same = map.size() == found.size();
        for (int i = 0; same && i < found.size(); i++) same = map.getBiomeWrapper(i) == found.get(i).biome && map.getBlockStateWrapper(i) == found.get(i).blockState;
        return same;
    }
}
