package bons.furious.patch.save_writer;

import com.mojang.logging.LogUtils;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * Bons and Furious switches vanilla_background_saves and vanilla_background_level_dat (Minecraft 1.20.1 on Forge 47.4.16,
 * both sides; acts on the server thread of a running server, dedicated or integrated). SRG member names.
 *
 * An autosave on the server thread builds every dirty saved-data file (DimensionDataStorage.save -> SavedData.save(File)),
 * every player's .dat, advancements and stats file, and level.dat, and also gzips and writes each of them before the tick
 * can go on. On a reference server with one player one autosave held the server thread 588 ms, of which the Deflater and
 * the file system took about 165 ms for the saved data, about 80 ms for level.dat and about 10 ms for the player files.
 *
 * With the switch, the server thread still builds every file's content exactly as before (the NBT tag, serialized to its
 * uncompressed bytes by NbtIo.write; the advancements JSON text; the stats JSON text), at the same moment, and hands it
 * to one writer thread, which does what Minecraft's own code would have done with it: gzip it with the same stream stack
 * (NbtRecording), create the same temporary file and replace the old file through Util.safeReplaceFile, or write the
 * text with the same writer. Jobs run strictly one after the other in submission order, so a later save of a file always
 * lands after an earlier one. Files get the same bytes; they reach the disk a moment later.
 *
 * Waits (drain): every read through Minecraft's loaders (player data, advancements, stats, saved data, NbtIo's file
 * readers, level.dat readers of LevelStorageAccess) and every save that stays synchronous first waits until all
 * submitted jobs are written, so nothing in the game can read an older file than it would have. saveAllChunks with flush
 * (/save-all flush, server stop) and ServerLevel.save with flush wait too, and so do LevelStorageAccess.close (the world
 * lock), deleteLevel, makeWorldBackup and renameLevel. A JVM shutdown hook writes what is still queued (up to 60 s).
 *
 * Synchronous (Minecraft's code, after a wait) whenever: the switch is off; the call is not on the thread of a running
 * server (server stop runs after the server stopped running, so everything it saves is written at once); a SavedData
 * class declares its own save(File) (Mekanism, Create, Refined Storage, Structure Gel in this pack: custom file
 * handling around the write); a SavedData class has its own toString or hashCode (1.0.34: Minecraft formats the object
 * only when its write fails, on the server thread; none in this pack); PlayerEvent.SaveToFile has a listener (Forge
 * fires it after the player file is written; none in this pack).
 *
 * Failures: the writer catches what Minecraft's method catches and logs it with Minecraft's logger, level, message and
 * exception (from the writer thread). Where Minecraft would let an unchecked exception escape a save (an I/O error in the
 * middle of an advancements file surfaces there as JsonIOException), the writer logs it instead.
 *
 * Waits by file (1.1.1, switch vanilla_background_save_file_waits): a read through NbtIo's file readers or one of the
 * loaders waits only for the queued saves of the file it reads; a direct write through NbtIo waits for the queued saves of
 * the files in the same folder (the caller may fill a temporary file and move it over a file beside it); a SavedData class
 * that writes its own file waits for that file (drainForFile / drainForWrite / drainForFolder). The writer keeps its order,
 * so such a wait also covers everything queued before the save it waits for. Whole-world operations (flush, close, backup,
 * rename, delete, the level.dat readers of LevelStorageAccess, the queue limit, a failed recording) wait for everything, as
 * before. Until 1.1.0 every wait was for the whole queue: on a server with one large saved-data file the synchronous
 * level.dat write of each autosave then waited for that file's compression.
 * Recording without a lock per value (1.1.1, switch vanilla_background_save_direct_recorder): see NbtRecording.
 *
 * -Dbons_and_furious.backgroundSaves=false / -Dbons_and_furious.backgroundLevelDat=false: Minecraft's code on every save.
 * -Dbons_and_furious.backgroundSaves.shadow=true (verification runs): each deferred NBT file is also written the vanilla
 * way into memory on the server thread and compared with the writer's bytes (SHADOW_CHECKS / SHADOW_MISMATCHES, first 20
 * logged).
 */
public final class SaveWriter {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The logger LevelStorageSource and its LevelStorageAccess write to (same name as Minecraft's, so the same logger). */
    public static final Logger LEVEL_STORAGE_LOGGER = org.slf4j.LoggerFactory.getLogger(net.minecraft.world.level.storage.LevelStorageSource.class);
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.backgroundSaves", "true"));
    public static volatile boolean levelDatEnabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.backgroundLevelDat", "true"));
    public static final boolean SHADOW = Boolean.getBoolean("bons_and_furious.backgroundSaves.shadow");
    public static final AtomicLong SHADOW_CHECKS = new AtomicLong(), SHADOW_MISMATCHES = new AtomicLong();
    /** Counters for rigs: jobs written, uncompressed bytes handed over, drains that had to wait. */
    public static final AtomicLong JOBS = new AtomicLong(), BYTES = new AtomicLong(), WAITS = new AtomicLong();

    private static final Object LOCK = new Object();
    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
    private static long submitted, completed;          // guarded by LOCK
    private static Job running;                        // guarded by LOCK: the job the writer is writing now (1.1.1)
    private static volatile long pending;              // submitted - completed, read without the lock by drain()
    private static volatile long queuedBytes;          // uncompressed bytes waiting (written under LOCK)
    private static final long QUEUE_LIMIT = 256L << 20;
    private static volatile Thread worker;
    private static volatile boolean announced, hookAdded;
    private static final ClassValue<Boolean> OWN_SAVE_FILE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != SavedData.class; c = c.getSuperclass()) {
                try {
                    c.getDeclaredMethod("m_77757_", File.class);
                    return true;
                } catch (NoSuchMethodException ignored) {
                } catch (Throwable t) {
                    return true;
                }
            }
            return false;
        }
    };
    private static final ClassValue<Boolean> PLAIN_TO_STRING = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("toString").getDeclaringClass() == Object.class && type.getMethod("hashCode").getDeclaringClass() == Object.class;
            } catch (Throwable t) {
                return false;
            }
        }
    };

    private SaveWriter() {
    }

    /**
     * A unit of work for the writer thread: what to write (Minecraft's own calls) and Minecraft's handling of what its own
     * method catches (logging; anything else is passed on).
     *
     * Since 1.0.36 one named final class whose superclass is Object, with the two actions as lambdas, instead of an abstract
     * class with an anonymous subclass per kind of save. Forge's EventSubclassTransformer looks at every class the game
     * loads and loads its superclass through the loading thread's context class loader. A ForkJoinPool common-pool thread
     * has the JVM's application class loader there, which cannot see our classes, so when such a thread was the first to
     * use SaveWriter (an NbtIo file read waits on it), linking SaveWriter loaded the four anonymous subclasses for the
     * verifier and each logged "Could not find parent ...SaveWriter$Job for class ...SaveWriter$N" plus "An error occurred
     * building event handler" at ERROR (the classes still loaded unchanged). Object and the JDK's own types are found by
     * every class loader, and lambdas are defined as hidden classes, which no transformer sees. What a job does, when, on
     * which thread and in which order is exactly as before: the same statements, now in the lambda bodies.
     */
    static final class Job {
        final Write write;
        final Consumer<Throwable> failed;
        long bytes;
        /** 1.1.1 (waits by file): position in submission order (1 = first), set under LOCK. */
        long seq;
        /** 1.1.1: the files this job writes or replaces (a temporary file stands for its folder); null = not known. */
        File[] files;
        /** 1.1.1: what the files and their folders are called for the waits; worked out by the first wait that looks. */
        volatile String[] fileKeys, folderKeys;

        Job(Write write, Consumer<Throwable> failed) {
            this.write = write;
            this.failed = failed;
        }

        /** File-system lookups: never called with LOCK held. A null key means "cannot tell" and matches every caller. */
        void keys() {
            if (this.fileKeys != null) return;
            File[] fs = this.files == null ? new File[0] : this.files;
            String[] fk = new String[fs.length], dk = new String[fs.length];
            for (int i = 0; i < fs.length; i++) {
                File f = fs[i];
                fk[i] = fileKey(f);
                File parent = f == null ? null : f.getAbsoluteFile().getParentFile();
                dk[i] = parent == null ? null : folderKey(parent);
            }
            this.folderKeys = dk;
            this.fileKeys = fk;                         // last: a reader that sees fileKeys also sees folderKeys
        }

        /** Whether this job writes or replaces the file (folder false) or a file in the folder (folder true) of that name. */
        boolean touches(String key, boolean folder) {
            String[] ks = folder ? this.folderKeys : this.fileKeys;
            if (ks == null || ks.length == 0) return true;   // a job that names no file: assume it matters
            for (String k : ks) if (k == null || k.equals(key)) return true;
            return false;
        }
    }

    /** The writing part of a job: may throw what Minecraft's calls in it throw. */
    @FunctionalInterface
    interface Write {
        void run() throws Exception;
    }

    // ------------------------------------------------------------------------------------------------ eligibility

    /** Forge's current server (offline harnesses, which cannot initialise ServerLifecycleHooks, put their own here). */
    public static volatile java.util.function.Supplier<MinecraftServer> currentServer = ServerLifecycleHooks::getCurrentServer;

    /** True when the current thread is the thread of a running server (the only place saves are deferred). */
    public static boolean onRunningServerThread() {
        MinecraftServer server = currentServer.get();
        return server != null && server.m_130010_() && server.m_18695_();
    }

    public static boolean deferSaves() {
        return enabled && onRunningServerThread();
    }

    public static boolean deferLevelDat() {
        return levelDatEnabled && onRunningServerThread();
    }

    /**
     * SavedData.save(File): deferred unless its class declares its own save(File) (custom file handling) or, since 1.0.34,
     * its own toString or hashCode. Minecraft formats the object only for its "Could not save data {}" error, on the server
     * thread; a deferred save logs that error from the writer thread, where only Object's toString (class name and identity
     * hash) is safe to call and gives the same text. 1.0.33 formatted such objects up front on every save instead.
     */
    public static boolean deferSavedData(SavedData data) {
        return deferSaves() && !OWN_SAVE_FILE.get(data.getClass()) && PLAIN_TO_STRING.get(data.getClass());
    }

    /**
     * Whether Forge's PlayerEvent.SaveToFile has a listener (offline harnesses, where Forge's event classes lack the
     * no-argument constructor its transformer adds, put their own here).
     */
    public static volatile java.util.function.BooleanSupplier playerSaveEventListened = PlayerSaveEvent::hasListeners;

    /** PlayerDataStorage.save: deferred only while PlayerEvent.SaveToFile has no listener (it is fired after the write). */
    public static boolean deferPlayerData() {
        return deferSaves() && !playerSaveEventListened.getAsBoolean();
    }

    // ------------------------------------------------------------------------------------------------ submissions

    /** SavedData.save(File) -> NbtIo.writeCompressed(tag, file), deferred. */
    public static void submitSavedData(CompoundTag tag, File file, SavedData data, Logger savedDataLogger) {
        NbtRecording rec = NbtRecording.record(tag, sizeHint(file));
        rememberSize(file, rec.size());
        if (rec.failure != null) {
            writeNow(rec, file);   // Minecraft's result for a tag that cannot be written: partial file, the throwable propagates
            return;
        }
        shadow(tag, rec, file);
        // 1.0.34: no up-front String.valueOf(data); deferSavedData admits only classes with Object's toString and hashCode,
        // so the object itself is formatted, only if the write fails, to the text Minecraft's own error line would carry
        submit(new Job(() -> rec.writeTo(file), t -> {
            if (t instanceof IOException) savedDataLogger.error("Could not save data {}", data, t);
            else unexpected(file, t);
        }), rec.size(), file);
    }

    /** NbtIo.writeCompressed(tag, temp) where temp is a DeferredFile: record now, write with the replace job. */
    public static void record(CompoundTag tag, DeferredFile temp) {
        File sized = new File(temp.folder, temp.prefix);          // level.dat's temporary files share the prefix "level"
        NbtRecording rec = NbtRecording.record(tag, sizeHint(sized));
        rememberSize(sized, rec.size());
        temp.recording = rec;
        if (rec.failure != null) {
            // Minecraft created the temporary file before writing it: do the same now, then fail as it would
            drain();
            File real;
            try {
                real = File.createTempFile(temp.prefix, temp.suffix, temp.folder);
            } catch (IOException e) {
                throw NbtRecording.<RuntimeException>sneaky(e);
            }
            writeNow(rec, real);
            return;
        }
        shadow(tag, rec, temp);
    }

    /**
     * Util.safeReplaceFile(current, temp, old) where temp is a DeferredFile: the writer creates the temporary file, writes
     * it and replaces current with it. onFailure gets what Minecraft's catch (Exception) would have caught.
     */
    public static void submitReplace(DeferredFile temp, File current, File old, Consumer<Exception> onFailure) {
        NbtRecording rec = temp.recording;
        submit(new Job(() -> {
            File real = File.createTempFile(temp.prefix, temp.suffix, temp.folder);
            rec.writeTo(real);
            Util.m_137462_(current, real, old);
        }, t -> {
            if (t instanceof Exception e) onFailure.accept(e);
            else unexpected(current, t);
        }), rec == null ? 0 : rec.size(), current, old, temp);
    }

    /** PlayerAdvancements.save: the writer for the captured JSON text (FileUtil.createDirectoriesSafe(dir) first). */
    public static BufferedWriter captureText(Path dir, Path path, Charset charset, OpenOption[] options, Logger advancementsLogger) {
        return new BufferedWriter(new TextCapture(text -> submit(new Job(() -> {
            FileUtil.m_257659_(dir);
            try (BufferedWriter writer = Files.newBufferedWriter(path, charset, options)) {
                writer.write(text);
            }
        }, t -> {
            if (t instanceof IOException) advancementsLogger.error("Couldn't save player advancements to {}", path, t);
            else unexpected(path.toFile(), t);
        }), text.length(), fileOf(path))));
    }

    /** ServerStatsCounter.save: FileUtils.writeStringToFile(file, text) on the writer. */
    @SuppressWarnings("deprecation")
    public static void submitStats(File file, String text, Logger statsLogger) {
        submit(new Job(() -> org.apache.commons.io.FileUtils.writeStringToFile(file, text), t -> {
            if (t instanceof IOException) statsLogger.error("Couldn't save stats", t);
            else unexpected(file, t);
        }), text.length(), file);
    }

    private static void writeNow(NbtRecording rec, File file) {
        drain();
        try {
            rec.writeTo(file);
        } catch (Throwable t) {
            throw NbtRecording.<RuntimeException>sneaky(t);
        }
    }

    private static void unexpected(File file, Throwable t) {
        LOGGER.error("Bons and Furious: vanilla_background_saves could not write {}", file, t);
    }

    private static void shadow(CompoundTag tag, NbtRecording rec, File file) {
        if (!SHADOW) return;
        try {
            ByteArrayOutputStream vanilla = new ByteArrayOutputStream(), ours = new ByteArrayOutputStream();
            NbtIo.m_128947_(tag, vanilla);
            rec.writeTo(ours);
            SHADOW_CHECKS.incrementAndGet();
            if (!Arrays.equals(vanilla.toByteArray(), ours.toByteArray())) {
                long m = SHADOW_MISMATCHES.incrementAndGet();
                if (m <= 20) LOGGER.warn("Bons and Furious: vanilla_background_saves shadow mismatch #{} for {}: {} vanilla bytes, {} from the recording",
                        m, file, vanilla.size(), ours.size());
            }
        } catch (Throwable t) {
            LOGGER.warn("Bons and Furious: vanilla_background_saves shadow check of {} failed: {}", file, t.toString());
        }
    }

    // ------------------------------------------------------------------------------------------------ the writer

    static void submit(Job job, long bytes, File... files) {
        // bounded memory: with more than QUEUE_LIMIT uncompressed bytes waiting, let the writer catch up first
        if (queuedBytes > QUEUE_LIMIT) drain();
        job.bytes = bytes;
        job.files = files;
        synchronized (LOCK) {
            if (worker == null) start();
            QUEUE.addLast(job);
            submitted++;
            job.seq = submitted;
            pending = submitted - completed;
            queuedBytes += bytes;
            LOCK.notifyAll();
        }
        BYTES.addAndGet(bytes);
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: vanilla_background_saves applies (saved data, player and level files are compressed and written on one background writer; reads and flushes wait for it){}",
                    SHADOW ? " - shadow verification on" : "");
        }
    }

    private static void start() {
        Thread t = new Thread(SaveWriter::loop, "Bons and Furious save writer");
        t.setDaemon(true);
        worker = t;
        t.start();
        if (!hookAdded) {
            hookAdded = true;
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> drain(60_000L), "Bons and Furious save writer flush"));
            } catch (IllegalStateException ignored) {
                // the JVM is already shutting down
            }
        }
    }

    private static void loop() {
        while (true) {
            Job job;
            synchronized (LOCK) {
                while (QUEUE.isEmpty()) {
                    try {
                        LOCK.wait();
                    } catch (InterruptedException ignored) {
                        // keep serving: queued saves must still be written
                    }
                }
                job = QUEUE.pollFirst();
                running = job;
            }
            try {
                job.write.run();
                JOBS.incrementAndGet();
            } catch (Throwable t) {
                try {
                    job.failed.accept(t);
                } catch (Throwable ignored) {
                    // logging must not stop the writer
                }
            } finally {
                synchronized (LOCK) {
                    running = null;
                    completed++;
                    pending = submitted - completed;
                    queuedBytes -= job.bytes;
                    LOCK.notifyAll();
                }
            }
        }
    }

    /** Waits until every job submitted so far is written (no-op when nothing is pending or on the writer itself). */
    public static void drain() {
        if (pending == 0 || Thread.currentThread() == worker) return;
        drain(Long.MAX_VALUE);
    }

    private static void drain(long timeoutMs) {
        if (Thread.currentThread() == worker) return;
        boolean interrupted = false;
        long deadline = timeoutMs == Long.MAX_VALUE ? Long.MAX_VALUE : System.currentTimeMillis() + timeoutMs;
        synchronized (LOCK) {
            long target = submitted;
            if (completed < target) WAITS.incrementAndGet();
            while (completed < target) {
                long left = deadline == Long.MAX_VALUE ? 0L : deadline - System.currentTimeMillis();
                if (deadline != Long.MAX_VALUE && left <= 0) break;
                try {
                    LOCK.wait(left);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    // ------------------------------------------------------------------------------------------------ waits by file (1.1.1)

    /**
     * Switch vanilla_background_save_file_waits (since 1.1.1). On: the waits below look only at the queued saves that matter
     * to the caller. Off, or -Dbons_and_furious.backgroundSaves.fileWaits=false: every wait is for the whole queue, as in 1.1.0.
     */
    public static final boolean FILE_WAITS = switchOn("vanilla_background_save_file_waits", "bons_and_furious.backgroundSaves.fileWaits");
    /** Counters for rigs: waits by file that found nothing queued for the caller, that waited for part of the queue, and that could not tell (whole queue). */
    public static final AtomicLong FILE_WAITS_NONE = new AtomicLong(), FILE_WAITS_PART = new AtomicLong(), FILE_WAITS_UNKNOWN = new AtomicLong();
    private static final ThreadLocal<File> WAITED_WRITE = new ThreadLocal<>();
    private static final ConcurrentHashMap<String, String> FOLDER_KEYS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> LAST_SIZES = new ConcurrentHashMap<>();
    private static volatile boolean fileWaitsAnnounced;

    /** A config switch that a -D flag can turn off for one start (on when no config can be read, as in offline harnesses). */
    static boolean switchOn(String key, String property) {
        if ("false".equalsIgnoreCase(System.getProperty(property, "true"))) return false;
        try {
            return bons.pure.config.PureConfig.isEnabled(key);
        } catch (Throwable t) {
            return true;
        }
    }

    static File fileOf(Path path) {
        try {
            return path == null ? null : path.toFile();
        } catch (Throwable t) {
            return null;                                   // a path of another file system: not known
        }
    }

    private static String below(String folderKey, String name) {
        String f = folderKey.endsWith(File.separator) ? folderKey.substring(0, folderKey.length() - 1) : folderKey;
        return f + File.separatorChar + name.toLowerCase(Locale.ROOT);
    }

    /**
     * What a file is called for the waits: its real path when it exists (links resolved), else the real path of its folder
     * plus its name; lower-cased, which on a case-sensitive file system can only add a wait. Null when it cannot be worked
     * out: the caller then waits for the whole queue.
     */
    static String fileKey(File file) {
        if (file == null) return null;
        try {
            File abs = file.getAbsoluteFile();
            Path p = abs.toPath();
            if (Files.exists(p)) return p.toRealPath().toString().toLowerCase(Locale.ROOT);
            File parent = abs.getParentFile();
            String folder = parent == null ? null : folderKey(parent);
            return folder == null ? null : below(folder, abs.getName());
        } catch (Throwable t) {
            return null;
        }
    }

    /** The real path of a folder, lower-cased (remembered per spelling); for a folder that does not exist yet, its parent's plus its name. */
    static String folderKey(File folder) {
        if (folder == null) return null;
        try {
            File abs = folder.getAbsoluteFile();
            String raw = abs.getPath();
            String known = FOLDER_KEYS.get(raw);
            if (known != null) return known;
            Path p = abs.toPath();
            if (!Files.isDirectory(p)) {
                File parent = abs.getParentFile();
                String above = parent == null || parent.equals(abs) ? null : folderKey(parent);
                return above == null ? null : below(above, abs.getName());    // not remembered: it does not exist yet
            }
            String key = p.toRealPath().toString().toLowerCase(Locale.ROOT);
            if (FOLDER_KEYS.size() > 512) FOLDER_KEYS.clear();
            FOLDER_KEYS.put(raw, key);
            return key;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Before a read of this file (NbtIo's file readers, a loader's test for it) or a write of it in place by its owner: waits
     * for the queued saves that write or replace exactly this file.
     */
    public static void drainForFile(File file) {
        if (pending == 0 || Thread.currentThread() == worker) return;
        if (!FILE_WAITS || file == null) drain(Long.MAX_VALUE);
        else drainFor(fileKey(file), false);
    }

    public static void drainForFile(Path path) {
        if (pending == 0 || Thread.currentThread() == worker) return;
        drainForFile(fileOf(path));
    }

    /**
     * Before code outside the writer writes this file through NbtIo: waits for the queued saves of every file in the same
     * folder, because the caller may be filling a temporary file that it then moves over a file beside it. A write that
     * SavedData.save announced (announceWrite) has had its wait.
     */
    public static void drainForWrite(File file) {
        if (pending == 0 || Thread.currentThread() == worker) return;
        if (!FILE_WAITS || file == null) {
            drain(Long.MAX_VALUE);
            return;
        }
        if (WAITED_WRITE.get() == file) return;
        File parent = file.getAbsoluteFile().getParentFile();
        drainFor(parent == null ? null : folderKey(parent), true);
    }

    /** Before a synchronous save creates its temporary file in this folder and replaces a file there. */
    public static void drainForFolder(File folder) {
        if (pending == 0 || Thread.currentThread() == worker) return;
        if (!FILE_WAITS || folder == null) drain(Long.MAX_VALUE);
        else drainFor(folderKey(folder), true);
    }

    public static void drainForFolder(Path folder) {
        if (pending == 0 || Thread.currentThread() == worker) return;
        drainForFolder(fileOf(folder));
    }

    /**
     * SavedData.save, after drainForFile(file), right around its own NbtIo.writeCompressed(tag, file): that call's wait for
     * the folder is skipped (a SavedData class writes its own file, or a temporary file that becomes its own file, and its
     * own file is never queued while the class writes by itself). Null afterwards.
     */
    public static void announceWrite(File file) {
        if (file == null) WAITED_WRITE.remove();
        else WAITED_WRITE.set(file);
    }

    private static void drainFor(String key, boolean folder) {
        if (key == null) {
            FILE_WAITS_UNKNOWN.incrementAndGet();
            drain(Long.MAX_VALUE);
            return;
        }
        Job[] jobs;
        synchronized (LOCK) {
            int n = QUEUE.size() + (running == null ? 0 : 1);
            if (n == 0) return;
            jobs = new Job[n];
            int i = 0;
            if (running != null) jobs[i++] = running;
            for (Job j : QUEUE) jobs[i++] = j;
        }
        if (!fileWaitsAnnounced) {
            fileWaitsAnnounced = true;
            LOGGER.info("Bons and Furious: vanilla_background_save_file_waits applies (a read or a direct write waits only for the queued saves of its own file or folder)");
        }
        long target = 0;
        for (int i = jobs.length - 1; i >= 0; i--) {         // newest first: the first job that matters is the one to wait for
            Job j = jobs[i];
            j.keys();
            if (j.touches(key, folder)) {
                target = j.seq;
                break;
            }
        }
        if (target == 0) {
            FILE_WAITS_NONE.incrementAndGet();
            return;
        }
        FILE_WAITS_PART.incrementAndGet();
        boolean interrupted = false;
        synchronized (LOCK) {
            if (completed < target) WAITS.incrementAndGet();
            while (completed < target) {
                try {
                    LOCK.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    /** The size the last recording of this file had, plus a margin (0 = unknown): the direct recorder's first buffer. */
    static int sizeHint(File file) {
        if (!NbtRecording.DIRECT || file == null) return 0;
        Integer last = LAST_SIZES.get(file.getPath());
        if (last == null) return 0;
        long want = (long) last + (last >>> 4) + 4096;
        return want > Integer.MAX_VALUE - 16 ? 0 : (int) want;
    }

    static {
        // -Dbons_and_furious.backgroundSaves.metrics=true (rigs): the counters at exit
        if (Boolean.getBoolean("bons_and_furious.backgroundSaves.metrics")) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_background_save_file_waits: jobs written " + SaveWriter.JOBS.get()
                    + ", bytes handed over " + SaveWriter.BYTES.get() + ", waits that had to wait " + SaveWriter.WAITS.get() + ", waits by file with nothing queued for the caller "
                    + SaveWriter.FILE_WAITS_NONE.get() + ", for part of the queue " + SaveWriter.FILE_WAITS_PART.get() + ", not known (whole queue) "
                    + SaveWriter.FILE_WAITS_UNKNOWN.get() + ", direct recordings " + NbtRecording.DIRECT_RECORDINGS.get() + ", recordings compared "
                    + NbtRecording.VERIFIED.get() + ", differing " + NbtRecording.DIFFERENT.get() + ", shadow checks " + SaveWriter.SHADOW_CHECKS.get()
                    + ", shadow mismatches " + SaveWriter.SHADOW_MISMATCHES.get()), "Bons and Furious save summary"));
        }
    }

    /** Remembers the size of a large recording (1 MiB or more; at most 256 files). */
    static void rememberSize(File file, int size) {
        if (!NbtRecording.DIRECT || file == null) return;
        String k = file.getPath();
        if (size >= (1 << 20)) {
            if (LAST_SIZES.size() > 256) LAST_SIZES.clear();
            LAST_SIZES.put(k, size);
        } else if (!LAST_SIZES.isEmpty()) {
            LAST_SIZES.remove(k);
        }
    }

    /** Jobs submitted and not yet written (for tests and rigs). */
    public static long pending() {
        return pending;
    }

    // ------------------------------------------------------------------------------------------------ Forge's player-save event

    /**
     * Whether Forge's PlayerEvent.SaveToFile currently has any listener on MinecraftForge.EVENT_BUS (eventbus 6.2: its
     * ListenerList for that bus, which includes listeners of the parent event classes; true if it cannot be read).
     */
    static final class PlayerSaveEvent {
        private static volatile net.minecraftforge.eventbus.ListenerList listenerList;
        private static volatile int busId = -1;
        private static volatile boolean broken, noted;

        static boolean hasListeners() {
            if (broken) return true;
            try {
                if (listenerList == null) {
                    Object bus = net.minecraftforge.common.MinecraftForge.EVENT_BUS;
                    Field id = bus.getClass().getDeclaredField("busID");
                    id.setAccessible(true);
                    busId = id.getInt(bus);
                    listenerList = net.minecraftforge.eventbus.api.EventListenerHelper.getListenerList(
                            net.minecraftforge.event.entity.player.PlayerEvent.SaveToFile.class);
                }
                Object[] listeners = listenerList.getListeners(busId);
                boolean any = listeners.length > 0;
                if (!noted) {
                    noted = true;
                    LOGGER.info("Bons and Furious: vanilla_background_saves: player .dat files {} (PlayerEvent.SaveToFile has {} listener entries)",
                            any ? "stay synchronous" : "go to the background writer", listeners.length);
                }
                return any;
            } catch (Throwable t) {
                broken = true;
                LOGGER.warn("Bons and Furious: vanilla_background_saves cannot see Forge's PlayerEvent.SaveToFile listeners ({}); player .dat files stay synchronous", t.toString());
                return true;
            }
        }
    }
}
