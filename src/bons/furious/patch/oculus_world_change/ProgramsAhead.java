package bons.furious.patch.oculus_world_change;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.zip.CRC32C;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_parallel_program_compile (Oculus 1.8.0; client, Windows, NVIDIA; since 1.1.4).
 * Idea: ours.
 *
 * What happens without it. A world with shaders has about ninety programs of its own. The graphics driver turns each into code for the card when Oculus links it, one after
 * the other. It keeps the results on disk, so that is quick, except when it sees a program for the first time: after every change of the shader pack or one of its options, of
 * Oculus or of the driver. Then one world takes 20 to 30 seconds, and the game stands still.
 *
 * What the switch does. When Oculus starts to build a world, the programs it is about to make are listed ({@link ProgramList}; the final texts come from Oculus' own patcher and
 * are kept by oculus_shader_text_saved, so nothing is worked out twice). Those this driver has not had yet are compiled and linked right away by up to eight helper threads, each
 * with a small hidden window and a graphics context of its own, and thrown away. Then the helpers go and their windows are closed, before Oculus goes on: it makes the same programs
 * itself, as always, and the driver finds them in its own cache. Nothing of Oculus is replaced: a program that is missing from the list, or stands there in another form, is compiled
 * as before.
 *
 * Which programs the driver has had is a list of numbers in bons_and_furious_cache/driver_programs.bin, for one driver version. It may be deleted at any time. The driver can lose
 * its cache (emptied by hand, or full and cut down; it is one cache for every Java on the computer), so of every world one program this session has not seen yet is tried first; when that one
 * and another take long, only what this session has seen itself still counts.
 *
 * It may also not give the game at all what the helpers make (its cache is switched off, or has nowhere to write). So after the helpers one of their programs is linked once more in the game's
 * own context. When that takes long, and two more do as well, the switch stays off and is not tried again for a week.
 *
 * It stands aside when: the card is not NVIDIA's or the system not Windows (not measured there); the machine has fewer than six threads; the texts are not kept; the
 * game's graphics context has properties a helper cannot have; or anything goes wrong once (one line in the log, off until the game is started again).
 *
 * The switch colorwheel_parallel_program_compile uses the same helpers and the same list for the programs of Create's machines ({@link ColorwheelPrograms}); it does not need the kept texts.
 *
 * -Dbons_and_furious.parallelPrograms=false switches the helpers off for both; .threads=N sets their number; .file=<path> puts the list elsewhere, .file=none keeps it in memory.
 */
public final class ProgramsAhead {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "oculus_parallel_program_compile";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.parallelPrograms", "true"));
    /** Listed; new to the driver; made by helpers; made by the game's own thread while it waited; worlds with new programs; worlds whose programs the driver had lost; nanoseconds the game's thread spent here. */
    public static final AtomicLong LISTED = new AtomicLong(), NEW = new AtomicLong(), MADE = new AtomicLong(), OWN = new AtomicLong(), BUILDS = new AtomicLong(), LOST = new AtomicLong(), NANOS = new AtomicLong();
    /** Fewer new programs of a world are not worth a helper. */
    static final int FEWEST = 3;
    static int most = helpersFor(Runtime.getRuntime().availableProcessors());
    /** The game goes on alone when nothing at all was finished for this time. */
    static long patienceNanos = 60_000_000_000L;
    /** A program the driver finds again is linked much faster than this, one it has to compile much slower. */
    static long foundNanos = 40_000_000L;
    private static final int KNOWN_MOST = 40_000;
    /** A helper needs about 90 MB while it works. */
    private static final long HELPER_BYTES = 128L << 20;
    /** So long a driver that does not give the game what the helpers made is left alone. */
    private static final long USELESS_MILLIS = 7L * 24 * 60 * 60 * 1000;

    /** A program as the driver gets it: kinds and texts in the order in which the shaders are attached, attribute names and places in the order in which they are bound. */
    public record Program(String name, int[] kinds, String[] texts, String[] names, int[] places) {
        /** The same number for the same program; two programs with one number cost time, nothing else. */
        public long id() {
            long h = 0x9E3779B97F4A7C15L;
            for (int i = 0; i < kinds.length; i++) h = mix(mix(mix(h, kinds[i]), texts[i].hashCode()), texts[i].length());
            for (int i = 0; i < names.length; i++) h = mix(mix(h, names[i].hashCode()), places[i]);
            return h;
        }

        private static long mix(long h, long v) {
            h = (h ^ v) * 0xFF51AFD7ED558CCDL;
            return h ^ h >>> 32;
        }
    }

    /** What is asked of the window library and the driver; the offline proof has its own. */
    interface Driver {
        /** Name and version of the driver and the kind of context the game has, or null: not one this switch works with. The game's thread, like open and close. */
        String stamp();

        /** A hidden window with a context like the game's; 0 = there is none. */
        long open();

        /** The calling thread works with this window's context from now on. */
        void enter(long window);

        /** Compiles and links the program in the context of the calling thread and throws it away. The nanoseconds the link took, or -1 when the program does not compile or link. */
        long make(Program p);

        void leave();

        /** Only after the helper has left it. */
        void close(long window);
    }

    static Driver driver = new WindowsDriver();
    static BooleanSupplier distantHorizons = ProgramsAhead::distantHorizonsDraws;
    static LongSupplier answers = ShaderTexts::answers, memory = ProgramsAhead::freeMemory, clock = System::currentTimeMillis;
    private static final Object LOCK = new Object();
    // the game's thread only
    private static final Map<Object, Boolean> LISTED_BEFORE = new WeakHashMap<>();       // a world's programs in the loaded pack -> with Distant Horizons' programs
    private static final LongOpenHashSet KNOWN = new LongOpenHashSet(), SEEN = new LongOpenHashSet();      // the driver has had them, some time; it has made or found them in this session
    private static String stamp, asked = KEY;                          // the switch at work
    private static Path file;
    private static boolean opened;
    private static long useless;                                       // when it turned out that the driver does not give the game what the helpers made; 0 = it does, as far as is known
    private static boolean unlisted;                                   // the finished texts are not kept: a world's programs cannot be listed, Create's machines do not need that
    private static volatile boolean broken;

    private ProgramsAhead() {}

    static int helpersFor(int threads) {
        Integer set = Integer.getInteger("bons_and_furious.parallelPrograms.threads");
        return set != null ? Math.max(0, Math.min(16, set)) : threads < 6 ? 0 : Math.min(8, Math.max(2, threads / 3));
    }

    /** IrisRenderingPipeline's constructor, before the first program that comes from the pack. */
    public static void before(ProgramSet set, ProgramFallbackResolver resolver, Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures) {
        before(set, distant -> {
            // The terrain's texts depend on this setting. Oculus gives it this value itself, further down in the same constructor; nothing it does before then reads it.
            WorldRenderingSettings.INSTANCE.setUseSeparateAo(set.getPackDirectives().shouldUseSeparateAo());
            return ProgramList.of(set, resolver, textures, distant);
        });
    }

    static void before(Object world, Function<Boolean, List<ProgramList.Step>> list) {
        if (!enabled || broken || unlisted || most == 0) return;
        long t = System.nanoTime();
        try {
            asked = KEY;
            if (!opened) open();
            if (stamp == null) return;
            boolean distant = distantHorizons.getAsBoolean();
            Boolean earlier = LISTED_BEFORE.get(world);
            if (earlier != null && (earlier || !distant)) return;      // built in this session already: the driver has every program of this world
            if (make(list.apply(distant))) LISTED_BEFORE.put(world, distant);
        } catch (Throwable e) {                                        // whatever it is: Oculus goes on without the helpers, as it always did
            standAside(e);
        } finally {
            NANOS.addAndGet(System.nanoTime() - t);
        }
    }

    /** Whether there can be helpers at all. The game's thread. */
    static boolean ready(String who) {
        if (!enabled || broken || most == 0) return false;
        try {
            asked = who;
            if (!opened) open();
        } catch (Throwable e) {
            standAside(e);
        }
        return stamp != null && !broken;
    }

    /** Programs the game makes itself as soon as this returns, each of them, one after the other. Two are worth a helper: the game's own thread makes one of them. */
    static void together(String who, List<Program> programs) {
        if (!ready(who)) return;
        long t = System.nanoTime();
        try {
            Build build = new Build(2, 1);
            try {
                for (Program p : programs) {
                    LISTED.incrementAndGet();
                    long id = p.id();
                    if (SEEN.add(id)) build.offer(id, p);
                }
                build.help();
            } finally {
                build.dismiss();
            }
            build.check();
            build.settle();
        } catch (Throwable e) {
            standAside(e);
        } finally {
            NANOS.addAndGet(System.nanoTime() - t);
        }
    }

    /** One world's programs. False: something went wrong, or the programs of a world cannot be listed. */
    private static boolean make(List<ProgramList.Step> steps) {
        Build build = new Build(FEWEST, 0);
        LongOpenHashSet all = new LongOpenHashSet();
        try {
            List<Program> had = new ArrayList<>();
            boolean checked = false;
            for (ProgramList.Step s : steps) {
                long before = answers.getAsLong();
                Program p;
                try {
                    p = s.make().get();
                } catch (RuntimeException e) {
                    continue;                                           // a program Oculus cannot patch: it meets the same fault in a moment and reports it
                }
                if (p == null) continue;
                if (!checked && answers.getAsLong() == before) {
                    unlisted = true;
                    LOGGER.info("Bons and Furious: {} stays off (the finished texts are not kept: oculus_shader_text_saved)", KEY);
                    return false;
                }
                checked = true;
                LISTED.incrementAndGet();
                long id = p.id();
                if (!all.add(id) || SEEN.contains(id)) continue;       // it stands in the list twice, or in the list of another world of this session
                if (!build.offer(id, p)) had.add(p);
            }
            if (lost(had)) {
                LOST.incrementAndGet();
                KNOWN.clear();
                KNOWN.addAll(SEEN);
                KNOWN.addAll(build.added);
                for (Program p : had) build.offer(p.id(), p);          // new again
            }
            build.help();
        } finally {
            build.dismiss();
        }
        build.check();
        if (!build.settle()) return false;
        SEEN.addAll(all);                                              // Oculus is about to make every one of them
        return true;
    }

    /** Whether the driver has lost what it had: one of them that comes quickly says no, two that take long say yes. A single one can be slow for another reason. */
    private static boolean lost(List<Program> had) {
        if (had.size() < FEWEST) return false;
        int slow = 0;
        for (int quarter : new int[] {2, 1, 3}) {
            long nanos = driver.make(had.get(had.size() * quarter / 4));
            if (nanos < 0) continue;                                   // does not compile: that says nothing
            if (nanos <= foundNanos) return false;
            if (++slow == 2) return true;
        }
        return false;
    }

    private record Made(Program program, long nanos) {}

    /** The programs that are new to the driver, and the helpers that make them. None of the helpers is left when the game goes on. */
    private static final class Build {
        private final int fewest, own;                                 // so many new ones are worth helpers; so many of them are for the game's own thread
        private final long begun = System.nanoTime();
        private final List<Program> held = new ArrayList<>();
        private final LongOpenHashSet added = new LongOpenHashSet();
        private final List<Helper> helpers = new ArrayList<>();
        private int given, used, room;
        private boolean started, windowless;
        private long again = -1;                                       // how long the driver took to find a helper's program in the game's context
        // guarded by LOCK
        private final ArrayDeque<Program> work = new ArrayDeque<>();
        private final List<Made> compiled = new ArrayList<>();         // by helpers, and beyond doubt the driver did not have them
        private int failed, inside;
        private boolean over;
        private long progress;

        Build(int fewest, int own) {
            this.fewest = fewest;
            this.own = own;
        }

        /** False: the driver has had this one before. */
        boolean offer(long id, Program p) {
            if (!KNOWN.add(id)) return false;
            added.add(id);
            NEW.incrementAndGet();
            if (started) hand(p);
            else {
                held.add(p);
                if (held.size() >= fewest) for (Program h : held) hand(h);
                // else: too few new programs so far, the game makes them as always
            }
            return true;
        }

        void hand(Program p) {
            synchronized (LOCK) {
                if (broken) return;
                work.add(p);
                LOCK.notify();
            }
            if (!started) {
                started = true;
                BUILDS.incrementAndGet();
                room = (int) Math.max(1, Math.min(most, memory.getAsLong() / HELPER_BYTES));
            }
            given++;
            if (windowless || helpers.size() >= Math.min(room, given - own)) return;
            long window = driver.open();
            if (window == 0) {
                windowless = true;                                     // the helpers there are, and the game's own thread, do all of it
                return;
            }
            Helper h = new Helper(this, window);
            helpers.add(h);
            used = helpers.size();
            synchronized (LOCK) {
                inside++;
            }
            try {
                h.start();
            } catch (OutOfMemoryError e) {                             // no thread to be had
                out(h, true);
                windowless = true;
            }
        }

        /** The game's thread takes part until nothing is left. */
        void help() {
            for (Program p; (p = next()) != null; ) {
                long nanos = driver.make(p);
                OWN.incrementAndGet();
                made(p, nanos, false);
            }
        }

        /** Every helper finishes the program it has and leaves its window; then the windows are closed. One that is stuck in the driver keeps its window until the game ends. */
        void dismiss() {
            if (helpers.isEmpty()) return;
            synchronized (LOCK) {
                over = true;
                work.clear();                                          // empty already, unless something went wrong
                LOCK.notifyAll();
            }
            if (!allOut()) standAside("a helper has not come back from the driver");
            LongArrayList free = new LongArrayList();
            synchronized (LOCK) {
                for (Helper h : helpers) if (h.free) free.add(h.window);
            }
            helpers.clear();
            for (long window : free) {
                try {
                    driver.close(window);
                } catch (Throwable e) {
                    standAside(e);                                     // and the others are closed all the same
                }
            }
        }

        /** Does the driver give the game what the helpers made? One of the three programs that took them longest must come quickly now. When none does, the helpers' work is for nothing, in every session. */
        void check() {
            List<Made> tried;
            synchronized (LOCK) {
                if (broken || compiled.size() < 3) return;
                tried = new ArrayList<>(compiled);
            }
            tried.sort(Comparator.comparingLong(Made::nanos).reversed());
            for (Made m : tried.subList(0, Math.min(3, tried.size()))) {
                long nanos = driver.make(m.program);
                // On a busy computer finding it can take longer than usual, but a helper's time grows even more there, and says less about what compiling costs the game's own thread.
                if (nanos >= 0 && nanos <= Math.max(foundNanos, Math.min(m.nanos / 4, 10 * foundNanos))) {
                    again = nanos;
                    return;
                }
            }
            KNOWN.clear();
            useless = clock.getAsLong();
            save();
            standAside("this graphics driver does not give the game what the helpers have made, its shader cache may be switched off"
                    + (file == null ? "" : "; next try in a week, or when " + file + " is deleted"));
        }

        /** What the driver has now counts as known. One or two new programs of a world were left to Oculus and stay new; after a fault nothing of this build counts. */
        boolean settle() {
            if (broken || !started && own == 0) {
                for (long id : added) KNOWN.remove(id);
                return !broken;
            }
            if (!started) {                                            // one the game makes right now
                if (!added.isEmpty()) save();
                return true;
            }
            LOGGER.info("Bons and Furious: {}: {} shader programs this graphics driver did not have were made side by side in {} s ({} helpers{}){}", asked, given,
                    String.format(Locale.ROOT, "%.1f", (System.nanoTime() - begun) / 1e9), used, again < 0 ? "" : ", found again in " + again / 1_000_000 + " ms",
                    failed == 0 ? "" : "; " + failed + " do not compile");
            save();
            return true;
        }

        private Program next() {
            synchronized (LOCK) {
                return broken ? null : work.poll();
            }
        }

        /** A helper's next piece of work; null: there is none and none will come. */
        Program take() {
            synchronized (LOCK) {
                for (;;) {
                    if (broken) return null;
                    Program p = work.poll();
                    if (p != null || over) return p;
                    try {
                        LOCK.wait();
                    } catch (InterruptedException e) {
                        return null;
                    }
                }
            }
        }

        void made(Program p, long nanos, boolean helper) {
            synchronized (LOCK) {
                if (nanos < 0) failed++;
                if (helper && nanos >= 4 * foundNanos) compiled.add(new Made(p, nanos));
                progress = System.nanoTime();
            }
        }

        /** A helper has nothing more to do with its window, or could not leave it. */
        void out(Helper h, boolean free) {
            synchronized (LOCK) {
                h.free = free;
                inside--;
                progress = System.nanoTime();
                LOCK.notifyAll();
            }
        }

        /** Waits for the helpers. False: one is still there, and nothing at all was finished for so long. */
        private boolean allOut() {
            boolean interrupted = false;
            try {
                synchronized (LOCK) {
                    progress = System.nanoTime();
                    while (inside > 0) {
                        long left = patienceNanos - (System.nanoTime() - progress);
                        if (left <= 0) return false;
                        try {
                            LOCK.wait(Math.min(1000, left / 1_000_000 + 1));
                        } catch (InterruptedException e) {
                            interrupted = true;
                        }
                    }
                    return true;
                }
            } finally {
                if (interrupted) Thread.currentThread().interrupt();
            }
        }
    }

    private static final class Helper extends Thread {
        private final Build build;
        private final long window;
        private boolean free;                                          // guarded by LOCK

        Helper(Build build, long window) {
            super("Bons and Furious shader helper");
            this.build = build;
            this.window = window;
            setDaemon(true);
            setPriority(NORM_PRIORITY);                                // the game's thread has the highest, and would hand it on
        }

        @Override
        public void run() {
            boolean in = false, out = false;
            try {
                try {
                    driver.enter(window);
                    in = true;
                    for (Program p; (p = build.take()) != null; ) {
                        long nanos = driver.make(p);
                        MADE.incrementAndGet();
                        build.made(p, nanos, true);
                    }
                } catch (Throwable e) {
                    standAside(e);
                }
                if (in) driver.leave();
                out = true;
            } catch (Throwable e) {
                standAside(e);
            } finally {
                build.out(this, out);                                  // the game's thread waits for this one
            }
        }
    }

    /** Off until the game is started again. */
    private static void standAside(Object why) {
        boolean first;
        synchronized (LOCK) {
            first = !broken;
            broken = true;                                             // before anything that can fail as well
            LOCK.notifyAll();
        }
        if (!first) return;
        try {
            LOGGER.info("Bons and Furious: {} stays off ({})", asked, String.valueOf(why));
        } catch (Throwable e) {
            // not even memory for this line; it is off all the same
        }
    }

    /** What this process can still get: memory that is free and not promised to anybody. */
    private static long freeMemory() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            return Math.min(os.getFreeMemorySize(), os.getFreeSwapSpaceSize());
        } catch (Throwable e) {
            return Long.MAX_VALUE;                                     // this Java does not say it: no limit
        }
    }

    // ---- which programs this driver has had

    private static final long FORMAT = 0x42464452_50524732L;          // "BFDRPRG2"

    private static void open() {
        opened = true;
        stamp = driver.stamp();
        if (stamp == null) {
            LOGGER.info("Bons and Furious: {} stays off (measured only on Windows, with NVIDIA's driver and the game's usual kind of graphics context)", asked);
            return;
        }
        String p = System.getProperty("bons_and_furious.parallelPrograms.file");
        file = p == null ? net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("bons_and_furious_cache").resolve("driver_programs.bin") : p.isBlank() || p.equals("none") ? null : Path.of(p);
        load();
        long since = clock.getAsLong() - useless;
        if (useless != 0 && since >= 0 && since < USELESS_MILLIS) {
            stamp = null;
            LOGGER.info("Bons and Furious: {} stays off (this graphics driver did not give the game what the helpers had made; next try a week after that, or when {} is deleted)", asked, file);
            return;
        }
        useless = 0;
        LOGGER.info("Bons and Furious: {} applies ({} helpers at most; this driver has had {} programs)", asked, most, KNOWN.size());
    }

    private static void load() {
        KNOWN.clear();
        useless = 0;
        if (file == null || !Files.isRegularFile(file)) return;
        try {
            byte[] all = Files.readAllBytes(file);
            if (all.length < 16) return;
            CRC32C c = new CRC32C();
            c.update(all, 0, all.length - 4);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(all));
            if (in.readLong() != FORMAT || !in.readUTF().equals(stamp)) return;           // another driver version keeps nothing of the old one
            long since = in.readLong();
            int n = in.readInt();
            if (n < 0 || in.available() != 8L * n + 4) return;
            long[] ids = new long[n];
            for (int i = 0; i < n; i++) ids[i] = in.readLong();
            if (in.readInt() != (int) c.getValue()) return;
            for (long id : ids) KNOWN.add(id);
            useless = since;
        } catch (IOException | RuntimeException e) {
            KNOWN.clear();                                             // every program counts as new: they are made once more, which is quick when the driver has them
        }
    }

    private static void save() {
        if (file == null) return;
        if (KNOWN.size() > KNOWN_MOST) KNOWN.clear();
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(8 * KNOWN.size() + 256);
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeLong(FORMAT);
            out.writeUTF(stamp);
            out.writeLong(useless);
            out.writeInt(KNOWN.size());
            for (long id : KNOWN) out.writeLong(id);
            CRC32C c = new CRC32C();
            c.update(bytes.toByteArray());
            out.writeInt((int) c.getValue());
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path next = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(next, bytes.toByteArray());
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Bons and Furious: {} could not write its list ({})", asked, e.toString());
            file = null;
        }
    }

    // ----

    private static boolean distantHorizonsDraws() {
        return net.minecraftforge.fml.loading.LoadingModList.get().getModFileById("distanthorizons") != null && Distant.draws();
    }

    /** Loaded only when Distant Horizons is there. What DHCompatInternal's constructor asks. */
    private static final class Distant {
        static boolean draws() {
            var configs = com.seibel.distanthorizons.api.DhApi.Delayed.configs;
            return configs != null && Boolean.TRUE.equals(configs.graphics().renderingEnabled().getValue());
        }
    }

    /** Offline proof only: as if the game had been closed. */
    static void restart() {
        broken = unlisted = false;
        LISTED_BEFORE.clear();
        KNOWN.clear();
        SEEN.clear();
        opened = false;
        stamp = null;
        useless = 0;
        for (AtomicLong a : List.of(LISTED, NEW, MADE, OWN, BUILDS, LOST, NANOS)) a.set(0);
    }

    static boolean off() {
        return broken;
    }

    /** Whether the driver has had this program, as far as is known (the rig's check asks it for every program Oculus really makes). */
    public static boolean known(long id) {
        return KNOWN.contains(id);
    }
}
