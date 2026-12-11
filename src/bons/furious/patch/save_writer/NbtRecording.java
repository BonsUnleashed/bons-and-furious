package bons.furious.patch.save_writer;

import com.mojang.logging.LogUtils;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.slf4j.Logger;

/**
 * Bons and Furious switches vanilla_background_saves / vanilla_background_level_dat (Minecraft 1.20.1 on Forge 47.4.16;
 * acts on the server thread of a running server): the uncompressed bytes of one NbtIo.writeCompressed call, taken on the
 * server thread, and their replay into the file on the writer thread.
 *
 * Minecraft's NbtIo.writeCompressed(tag, File) (m_128944_) opens a FileOutputStream and calls writeCompressed(tag,
 * OutputStream) (m_128947_), which writes NbtIo.write(tag, out) (m_128941_) through
 * DataOutputStream -> BufferedOutputStream -> GZIPOutputStream -> the file. Recording keeps the first two layers and puts
 * this stream where the GZIPOutputStream would be: it receives exactly the calls the GZIPOutputStream would receive
 * (8192-byte buffer flushes, large pass-through writes, the final partial buffer, flush, flush, close), in the same order,
 * because the BufferedOutputStream is built on the same (platform) thread with the same size.
 *
 * Replay builds the same three layers over a FileOutputStream on the writer thread and feeds the recorded writes through
 * the DataOutputStream: an 8192-byte or larger write passes straight through an empty BufferedOutputStream, a smaller one
 * is buffered exactly as the original buffer held it, so the GZIPOutputStream gets the same calls with the same lengths
 * and its Deflater produces the same bytes. Flushes recorded while NbtIo.write ran are replayed as flushes; the flushes and
 * close that came from closing the streams are produced by the replay's own try-with-resources, as in Minecraft.
 *
 * When NbtIo.write threw (a mod's tag that cannot be written), the recording keeps the bytes written before the throw and
 * the throwable; writing it reproduces Minecraft's result: the file holds a complete gzip of those bytes and the throwable
 * propagates with any close failure added as suppressed.
 *
 * 1.1.1, switch vanilla_background_save_direct_recorder (recording only; the replay is unchanged): java.io's
 * BufferedOutputStream takes its lock on every write call, and NBT is written one value per call, so recording a large
 * saved-data file (tens of megabytes) pays that lock tens of millions of times on the server thread. With the switch the
 * recording stream stands where the BufferedOutputStream stood and applies its buffering rule itself, without a lock: a
 * write of 8192 bytes or more first hands over what the buffer holds and then passes through; a smaller write that does not
 * fit hands the buffer over first; a single byte hands a full buffer over first; flush hands the buffer over and flushes;
 * close does flush, then close. The bytes go straight into the recording, and the recording notes the hand-overs: the same
 * list of writes, flushes and close as before, so the replay and the file are the same, byte for byte. The recording also
 * starts with a buffer of the size its file had the last time (SaveWriter.sizeHint) instead of doubling from 8 KB.
 * -Dbons_and_furious.backgroundSaves.directRecorder=false keeps the BufferedOutputStream for one start;
 * -Dbons_and_furious.backgroundSaves.directRecorder.verify=true (verification runs) records every tag both ways and
 * compares the two recordings (VERIFIED / DIFFERENT, first 20 logged). The existing shadow check of SaveWriter still
 * compares every file with Minecraft's own bytes.
 */
public final class NbtRecording extends OutputStream {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FLUSH = -1, CLOSE = -2, BYTE = -3;
    /** The buffer size of java.io.BufferedOutputStream(OutputStream) on a platform thread. */
    private static final int BUFFER = 8192;
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.backgroundSaves.directRecorder.verify");
    public static final boolean DIRECT = SaveWriter.switchOn("vanilla_background_save_direct_recorder", "bons_and_furious.backgroundSaves.directRecorder");
    /** Counters for rigs: recordings taken the direct way, recordings compared in verify mode, and those that differed. */
    public static final AtomicLong DIRECT_RECORDINGS = new AtomicLong(), VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong();
    private static volatile boolean announced;

    private byte[] data;
    private int size;
    private int[] ops = new int[16];
    private int nops;
    /** Number of ops recorded while NbtIo.write ran; the rest came from closing the streams. */
    private int writeOps = -1;
    /** What NbtIo.write threw, or null. */
    Throwable failure;
    /** Direct recording: bytes the BufferedOutputStream's buffer would hold now; -1 when a real BufferedOutputStream sits above this stream. */
    private int buffered = -1;

    private NbtRecording(int capacity, boolean direct) {
        this.data = new byte[Math.max(BUFFER, capacity)];
        if (direct) this.buffered = 0;
    }

    /** Server thread: the bytes NbtIo.writeCompressed would deflate for this tag. */
    public static NbtRecording record(CompoundTag tag) {
        return record(tag, 0);
    }

    /** As record(tag); sizeHint is the expected number of bytes (0 = unknown) and only sizes the first buffer. */
    public static NbtRecording record(CompoundTag tag, int sizeHint) {
        if (!DIRECT) return recordBuffered(tag);
        NbtRecording rec = recordDirect(tag, sizeHint);
        DIRECT_RECORDINGS.incrementAndGet();
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: vanilla_background_save_direct_recorder applies (saved data is recorded without a lock per value){}",
                    VERIFY ? " - verify mode, every tag recorded both ways" : "");
        }
        if (VERIFY) verify(tag, rec);
        return rec;
    }

    /** 1.1.0's recording: a real BufferedOutputStream above this stream. */
    private static NbtRecording recordBuffered(CompoundTag tag) {
        NbtRecording rec = new NbtRecording(BUFFER, false);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(rec))) {
            try {
                NbtIo.m_128941_(tag, out);
            } finally {
                rec.writeOps = rec.nops;
            }
        } catch (Throwable t) {
            rec.failure = t;
        }
        return rec;
    }

    /** 1.1.1: this stream in the BufferedOutputStream's place (see the class comment). */
    private static NbtRecording recordDirect(CompoundTag tag, int sizeHint) {
        NbtRecording rec = new NbtRecording(sizeHint, true);
        try (DataOutputStream out = new DataOutputStream(rec)) {
            try {
                NbtIo.m_128941_(tag, out);
            } finally {
                rec.writeOps = rec.nops;
            }
        } catch (Throwable t) {
            rec.failure = t;
        }
        return rec;
    }

    private static void verify(CompoundTag tag, NbtRecording direct) {
        try {
            NbtRecording buffered = recordBuffered(tag);
            VERIFIED.incrementAndGet();
            boolean same = direct.size == buffered.size && direct.nops == buffered.nops && direct.writeOps == buffered.writeOps
                    && (direct.failure == null) == (buffered.failure == null)
                    && Arrays.equals(direct.ops, 0, direct.nops, buffered.ops, 0, buffered.nops)
                    && Arrays.equals(direct.data, 0, direct.size, buffered.data, 0, buffered.size);
            if (!same) {
                long n = DIFFERENT.incrementAndGet();
                if (n <= 20) LOGGER.error("Bons and Furious: vanilla_background_save_direct_recorder verify: recording #{} differs (direct {} bytes / {} ops / {} while writing, "
                        + "buffered {} bytes / {} ops / {} while writing)", n, direct.size, direct.nops, direct.writeOps, buffered.size, buffered.nops, buffered.writeOps);
            }
        } catch (Throwable t) {
            LOGGER.warn("Bons and Furious: vanilla_background_save_direct_recorder verify failed: {}", t.toString());
        }
    }

    public Throwable failure() {
        return this.failure;
    }

    /** Uncompressed byte count (for the counters). */
    public int size() {
        return this.size;
    }

    private void op(int code) {
        if (this.nops == this.ops.length) this.ops = Arrays.copyOf(this.ops, this.ops.length * 2);
        this.ops[this.nops++] = code;
    }

    private void room(int n) {
        if (this.size + n > this.data.length) this.data = Arrays.copyOf(this.data, Math.max(this.data.length * 2, this.size + n));
    }

    /** Direct recording: what BufferedOutputStream.flushBuffer does: its buffer's content reaches the stream below as one write. */
    private void handOver() {
        if (this.buffered > 0) {
            op(this.buffered);
            this.buffered = 0;
        }
    }

    @Override
    public void write(int b) {
        if (this.buffered >= 0) {                              // BufferedOutputStream.write(int): a full buffer goes first
            if (this.buffered >= BUFFER) handOver();
            room(1);
            this.data[this.size++] = (byte) b;
            this.buffered++;
            return;
        }
        room(1);
        this.data[this.size++] = (byte) b;
        op(BYTE);
    }

    @Override
    public void write(byte[] b, int off, int len) {
        if ((off | len) < 0 || len > b.length - off) throw new IndexOutOfBoundsException();
        if (this.buffered >= 0) {
            if (len >= BUFFER) {                               // BufferedOutputStream: the buffer goes first, then the bytes pass through
                handOver();
                room(len);
                System.arraycopy(b, off, this.data, this.size, len);
                this.size += len;
                op(len);
                return;
            }
            if (len > BUFFER - this.buffered) handOver();      // does not fit: the buffer goes first
            room(len);
            System.arraycopy(b, off, this.data, this.size, len);
            this.size += len;
            this.buffered += len;
            return;
        }
        room(len);
        System.arraycopy(b, off, this.data, this.size, len);
        this.size += len;
        op(len);
    }

    @Override
    public void flush() {
        if (this.buffered >= 0) handOver();                    // BufferedOutputStream.flush(): the buffer, then the stream below
        op(FLUSH);
    }

    @Override
    public void close() {
        if (this.buffered >= 0) {                              // FilterOutputStream.close() of the BufferedOutputStream: flush(), then close below
            handOver();
            op(FLUSH);
        }
        op(CLOSE);
    }

    /** Writer thread (or the server thread for a failed recording): NbtIo.writeCompressed(tag, file) with the recorded bytes. */
    public void writeTo(File file) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            writeTo(fos);
        }
    }

    /** NbtIo.writeCompressed(tag, OutputStream) with the recorded bytes (also used by the shadow check into memory). */
    public void writeTo(OutputStream target) throws IOException {
        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(target)))) {
            int pos = 0;
            for (int i = 0; i < this.nops; i++) {
                int code = this.ops[i];
                boolean writePhase = i < this.writeOps;
                if (code >= 0) {
                    dos.write(this.data, pos, code);
                    pos += code;
                } else if (code == BYTE) {
                    dos.write(this.data[pos++]);
                } else if (code == FLUSH && writePhase) {
                    dos.flush();
                }
                // FLUSH/CLOSE ops of the close phase are produced again by this try-with-resources
            }
            if (this.failure != null) throw NbtRecording.<RuntimeException>sneaky(this.failure);
        }
    }

    @SuppressWarnings("unchecked")
    static <T extends Throwable> T sneaky(Throwable t) throws T {
        throw (T) t;
    }
}
