package bons.furious.patch.oculus_world_change;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32C;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The file behind {@link ShaderTexts}: finished texts under the SHA-256 of everything they were made from.
 *
 * <p>Layout: eight bytes of format name, then records one after the other: record mark, length on disk, unpacked length, key
 * (32 bytes), checksum of these; the text (deflate); its checksum. Records are only ever added at the end. A record that is cut
 * off or damaged is never used: the file counts as ended where the first damaged record head starts, and a damaged text is a
 * miss. One background thread writes. A second game in the same folder finds the file locked and only reads it.
 *
 * <p>The file never grows past its limit. When it is three quarters full at the start of the game, the newest half is kept.
 */
final class TextStore implements AutoCloseable {
    /** SHA-256 as four numbers. */
    record Key(long a, long b, long c, long d) {
        static Key of(byte[] sha256) {
            ByteBuffer x = ByteBuffer.wrap(sha256);
            return new Key(x.getLong(), x.getLong(), x.getLong(), x.getLong());
        }
    }

    private record Entry(long at, int packed, int raw) {}

    /** Changes with everything about the texts or their keys that is not in the keys themselves: a file with another name is not read and starts anew. */
    private static final long FORMAT = 0x42465348_54585432L;           // "BFSHTXT2"
    private static final int MARK = 0x42465458;                        // "BFTX"
    private static final int HEAD = 4 + 4 + 4 + 32 + 4;
    /** Longest text a record may hold (a sane bound for the lengths read from the file). */
    private static final int LONGEST = 64 << 20;

    private final Path file;
    private final long limit;
    private final FileChannel channel;
    /** Null: another game writes this file; it is only read here. */
    private final FileLock lock;
    private final Map<Key, Entry> index = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "Bons and Furious shader texts");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** Where the next record goes. The writer thread's after opening. */
    private volatile long end;
    private boolean cleaned;
    private volatile boolean dead;
    private volatile int damaged;

    private TextStore(Path file, long limit, FileChannel channel, FileLock lock) {
        this.file = file;
        this.limit = limit;
        this.channel = channel;
        this.lock = lock;
    }

    static TextStore open(Path file, long limit) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        TextStore s = opened(file, limit);
        if (s.lock != null && s.end > limit / 4 * 3 && s.shorten()) s = opened(file, limit);
        return s;
    }

    private static TextStore opened(Path file, long limit) throws IOException {
        FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        FileLock lock = null;
        try {
            lock = ch.tryLock(Long.MAX_VALUE - 1, 1, false);           // a byte beyond every record: other games can still read
        } catch (OverlappingFileLockException | IOException e) {
            // read only
        }
        TextStore s = new TextStore(file, limit, ch, lock);
        try {
            s.scan();
        } catch (IOException | RuntimeException e) {
            ch.close();
            throw e;
        }
        return s;
    }

    /** Lists the records; reads the file front to back, so its pages are in memory when the texts are asked for. */
    private void scan() throws IOException {
        long size = channel.size(), at = 8, from = 0;
        ByteBuffer window = ByteBuffer.allocate(1 << 20);
        window.limit(0);
        if (size >= 8) {
            window = fill(window, 0, size);
            if (window.getLong(0) != FORMAT) {                         // another format: this one starts anew
                end = 0;
                return;
            }
        } else {
            end = 0;
            return;
        }
        while (at + HEAD + 4 <= size) {
            if (at < from || at + HEAD > from + window.limit()) {
                from = at;
                window = fill(window, at, size);
                if (window.limit() < HEAD) break;
            }
            int p = (int) (at - from);
            int packed = window.getInt(p + 4), raw = window.getInt(p + 8);
            if (window.getInt(p) != MARK || packed < 0 || raw < 0 || packed > LONGEST || raw > LONGEST || checksum(window.array(), p, HEAD - 4) != window.getInt(p + HEAD - 4)
                    || at + HEAD + packed + 4 > size) break;
            index.put(new Key(window.getLong(p + 12), window.getLong(p + 20), window.getLong(p + 28), window.getLong(p + 36)), new Entry(at + HEAD, packed, raw));
            at += HEAD + packed + 4L;
        }
        end = at;
    }

    private ByteBuffer fill(ByteBuffer window, long at, long size) throws IOException {
        window.clear();
        window.limit((int) Math.min(window.capacity(), size - at));
        while (window.hasRemaining()) {
            int n = channel.read(window, at + window.position());
            if (n < 0) break;
        }
        window.flip();
        return window;
    }

    /** Keeps the newest records, half the limit; false = the file stays as it is. */
    private boolean shorten() {
        Path next = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            List<Entry> all = new ArrayList<>(index.values());
            all.sort(Comparator.comparingLong(Entry::at));
            long from = end;
            for (int i = all.size() - 1; i >= 0; i--) {
                long start = all.get(i).at - HEAD;
                if (end - start > limit / 2) break;
                from = start;
            }
            try (FileChannel out = FileChannel.open(next, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer name = ByteBuffer.allocate(8).putLong(0, FORMAT);
                while (name.hasRemaining()) out.write(name);
                for (long at = from; at < end; ) {
                    long n = channel.transferTo(at, end - at, out);
                    if (n <= 0) throw new IOException("short copy");
                    at += n;
                }
            }
            close();
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            try {
                Files.deleteIfExists(next);
            } catch (IOException ignored) {
                // left for the next start
            }
            return !channel.isOpen();                                  // closed already: open the old file again
        }
    }

    /** The bytes kept under the key, or null. */
    byte[] get(Key key) {
        Entry e = index.get(key);
        if (e == null || dead) return null;
        try {
            ByteBuffer b = ByteBuffer.allocate(e.packed + 4);
            while (b.hasRemaining()) if (channel.read(b, e.at + b.position()) < 0) throw new IOException("the file ends early");
            byte[] packed = b.array();
            if (checksum(packed, 0, e.packed) != b.getInt(e.packed)) return broken(key);
            byte[] raw = new byte[e.raw];
            Inflater inf = new Inflater();
            try {
                inf.setInput(packed, 0, e.packed);
                int n = 0;
                while (n < raw.length) {
                    int k = inf.inflate(raw, n, raw.length - n);
                    if (k == 0 && (inf.finished() || inf.needsInput() || inf.needsDictionary())) return broken(key);
                    n += k;
                }
            } finally {
                inf.end();
            }
            return raw;
        } catch (DataFormatException x) {
            return broken(key);
        } catch (IOException | RuntimeException x) {
            dead = true;
            return null;
        }
    }

    private byte[] broken(Key key) {
        damaged++;
        index.remove(key);
        return null;
    }

    /** Keeps the bytes under the key (written in the background; nothing happens when another game writes the file). */
    void put(Key key, byte[] raw) {
        if (lock == null || dead || raw.length > LONGEST || index.containsKey(key)) return;
        writer.execute(() -> append(key, raw));
    }

    private void append(Key key, byte[] raw) {
        if (dead || index.containsKey(key)) return;
        try {
            byte[] out = new byte[raw.length / 2 + 1024];
            int n = 0;
            Deflater def = new Deflater(3);
            try {
                def.setInput(raw);
                def.finish();
                while (!def.finished()) {
                    if (n == out.length) out = java.util.Arrays.copyOf(out, out.length * 2);
                    n += def.deflate(out, n, out.length - n);
                }
            } finally {
                def.end();
            }
            long at = Math.max(end, 8);
            if (at + HEAD + n + 4 > limit) return;                     // full: shortened at the next start
            if (!cleaned) {
                if (channel.size() > end) channel.truncate(end);       // the rest of a record that was cut off
                if (end == 0) writeFully(ByteBuffer.allocate(8).putLong(0, FORMAT), 0);
                cleaned = true;
            }
            ByteBuffer b = ByteBuffer.allocate(HEAD + n + 4);
            b.putInt(MARK).putInt(n).putInt(raw.length).putLong(key.a).putLong(key.b).putLong(key.c).putLong(key.d);
            b.putInt(checksum(b.array(), 0, HEAD - 4)).put(out, 0, n).putInt(checksum(out, 0, n));
            b.flip();
            writeFully(b, at);
            end = at + HEAD + n + 4;
            index.put(key, new Entry(at + HEAD, n, raw.length));
        } catch (IOException | RuntimeException e) {
            dead = true;
        }
    }

    private void writeFully(ByteBuffer b, long at) throws IOException {
        int start = b.position();
        while (b.hasRemaining()) channel.write(b, at + b.position() - start);
    }

    private static int checksum(byte[] b, int from, int length) {
        CRC32C c = new CRC32C();
        c.update(b, from, length);
        return (int) c.getValue();
    }

    int size() {
        return index.size();
    }

    long bytes() {
        return end;
    }

    int damaged() {
        return damaged;
    }

    boolean readOnly() {
        return lock == null;
    }

    boolean failed() {
        return dead;
    }

    /** Waits until everything handed over is in the file (tests and the end of a measurement). */
    void flush() throws InterruptedException {
        try {
            writer.submit(() -> { }).get();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() throws IOException {
        writer.shutdown();
        channel.close();
    }
}
