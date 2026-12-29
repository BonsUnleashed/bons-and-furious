package bons.furious.start;

import bons.pure.config.PureConfig;
import cpw.mods.modlauncher.TransformingClassLoader;
import cpw.mods.niofs.union.UnionFileSystem;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch start_class_preload (NeoForge 21.1, Mixin 0.8.7; both sides), part 1 of 5. Exact variant.
 *
 * What the game does. A large pack loads 90,000 to 100,000 classes until the title screen or until the server is up, almost all
 * of them on one thread, one after another: read from the jar, handed to every transformer, defined.
 *
 * What the switch does.
 * <ul>
 * <li>Recording: the gate in front of Mixin's launch plugin ({@link MixinGate}) notes the names of the classes the game asks
 *     for. When the start is over a background thread writes them to config/bons_and_furious/start-classes.gz with the mod file
 *     each came from and its parents ({@link ClassList}).</li>
 * <li>Preloading: on the next start, from the first game class on, up to four threads of lower priority load these classes
 *     ahead of the game ({@link Preloader}). When the game gets to one of them, it is there. After a mod update only the classes of
 *     the changed mod files (and classes built on them) are left out and recorded again.</li>
 * </ul>
 * While the switch works, the mods are constructed and set up on one thread, as with "maxThreads = 1" in fml.toml, and on a client the
 * setup steps run strictly one after another ({@link InOrder}): with the classes there already, steps that write to the same table
 * would otherwise meet far more often than in a start without it.
 *
 * The one internal difference (the "Exact variant" label): classes are loaded earlier and on other threads. No class is
 * initialised early and every class passes the same transformers, so the game does the same work minus the loading. Mixin
 * targets, coremod targets and classes in mixin packages are never preloaded.
 *
 * The first start, which records, is a little slower once.
 *
 * The switch steps aside, and the game starts as without it, when NeoForge reports loading errors, when Mixin or ModLauncher look
 * different from the versions it knows, and on processors with fewer than four threads.
 *
 * -Dbons_and_furious.startClassPreload=false switches it off for one start; .threads=N sets the number of threads;
 * .verify=true asks Mixin as well for every class the gate answers and reports contradictions at the end.
 *
 * Ported to 1.21.1: mod loading goes through one class on both sides (CommonModLoader), so one mixin lines up the steps; the check
 * of Forge's event classes is gone, because NeoForge's event bus changes no event class.
 */
public final class StartPreload {
    static final String KEY = "start_class_preload", PROPERTY = "bons_and_furious.startClassPreload";
    static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    private static final int REWRITE_FROM = 200;
    private static final AtomicBoolean BEGUN = new AtomicBoolean();
    private static final CountDownLatch STARTED = new CountDownLatch(1);
    /** The class our mixin lines the setup steps up in, on both sides. */
    private static final String ORDER = "net.neoforged.neoforge.internal.CommonModLoader";
    private static volatile boolean active;

    private StartPreload() {}

    /** From the mixin config plugin, on the main thread while Mixin prepares: starts the background thread once per game start. */
    public static void begin() {
        if (!BEGUN.compareAndSet(false, true)) return;
        try {
            if ("false".equalsIgnoreCase(System.getProperty(PROPERTY)) || !PureConfig.isEnabled(KEY)) return;
            int threads = threads();
            if (threads == 0 || !(StartPreload.class.getClassLoader() instanceof TransformingClassLoader loader)) return;
            // our own classes are loaded here: on the background thread they would wait for Mixin's lock, which this thread holds now
            Class<?>[] own = {MixinGate.class, MixinGate.Skip.class, ClassList.class, Preloader.class, Preloader.Worker.class, Preloader.Loading.class, InOrder.class, Background.class};
            Thread t = new Thread(new Background(loader, threads), "Bons and Furious start preload");
            t.setDaemon(true);
            t.setContextClassLoader(loader);
            active = true;
            t.start();
            LOGGER.debug("Bons and Furious: {} begins ({} threads, {} classes of its own)", KEY, threads, own.length);
        } catch (Throwable t) {
            LOGGER.debug("Bons and Furious: {} is not available here ({})", KEY, t.toString());
        }
    }

    /** The loading overlay is gone (client) or the server is up: preloading and recording end. */
    public static void started() {
        STARTED.countDown();
    }

    /**
     * From CommonModLoader.load and .finish, the setup steps of the mods. On a client NeoForge hands over the threads of the resource
     * reload: one step after another while this switch works. On a dedicated server it is NeoForge's own pool: see {@link #one}.
     */
    public static Executor order(Executor executor) {
        if (!FMLEnvironment.dist.isClient()) return one(executor);
        return active ? new InOrder(executor) : executor;
    }

    /** From CommonModLoader.begin, the construction of the mods: NeoForge's own pool, with one thread while this switch works. */
    public static Executor one(Executor pool) {
        if (!active) return pool;
        Executor e = InOrder.one(pool);
        LOGGER.debug("Bons and Furious: {}: the steps of the mods run on {}", KEY, e == pool ? "NeoForge's own pool, which has one thread" : "one thread instead of NeoForge's pool");
        return e;
    }

    static int threads() {
        int cores = Runtime.getRuntime().availableProcessors();
        int def = cores >= 8 ? 4 : cores >= 6 ? 3 : cores >= 4 ? 2 : 0;
        return Math.max(0, Math.min(16, Integer.getInteger(PROPERTY + ".threads", def)));
    }

    private static final class Background implements Runnable {
        private final TransformingClassLoader loader;
        private final int threads;

        Background(TransformingClassLoader loader, int threads) {
            this.loader = loader;
            this.threads = threads;
        }

        @Override
        public void run() {
            try {
                start();
            } catch (Throwable t) {
                active = false;
                LOGGER.info("Bons and Furious: {} steps aside, the game starts as without it ({})", KEY, t.toString());
            }
        }

        private void start() throws Throwable {
            boolean verify = Boolean.getBoolean(PROPERTY + ".verify");
            String at = System.getProperty(PROPERTY + ".file");            // for test runs that rebuild the game folder for every start
            Path file = at != null ? Path.of(at) : FMLPaths.CONFIGDIR.get().resolve("bons_and_furious").resolve("start-classes.gz");
            if (LoadingModList.get().hasErrors()) {                        // NeoForge ends in its error screen
                active = false;
                return;
            }
            String game = "neoforge " + FMLLoader.versionInfo().neoForgeVersion();
            Map<String, String> files = files();
            ClassList list = ClassList.read(file);
            boolean[] usable = list == null ? null : list.usable(files, game);
            int left = 0;
            if (usable != null) for (boolean b : usable) if (b) left++;

            MixinGate gate = MixinGate.install(verify, ORDER);     // waits until Mixin has prepared everything
            Queue<String> seen = MixinGate.newRecord();
            gate.record(seen);
            Preloader pre = null;
            if (left > 0) {
                pre = new Preloader(list, usable, gate::loadable, n -> loader.getLoadedClass(n) != null, n -> Class.forName(n, false, loader));
                pre.start(threads, loader);
            }
            LOGGER.debug("Bons and Furious: {}: {} of {} listed classes still hold, {} mod files known", KEY, left, list == null ? 0 : list.size(), files.size());

            boolean over = STARTED.await(15, TimeUnit.MINUTES);
            gate.record(null);
            Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
            if (pre != null) {
                pre.stop = true;
                for (int i = 0; i < 200 && pre.alive.get() > 0; i++) Thread.sleep(50);
                LOGGER.info("Bons and Furious: {} loaded {} classes ahead of the game on {} threads ({} waited for a parent class, {} the game had already, "
                                + "{} failed, {} skipped, {} not reached){}", KEY, pre.done.sum(), threads, pre.waited.sum(), pre.late.sum(), pre.failed.size(),
                        pre.skipped.size(), pre.open(), pre.trouble == null ? "" : "; stopped early: " + pre.trouble);
                if (!pre.failed.isEmpty() || !pre.skipped.isEmpty())
                    LOGGER.debug("Bons and Furious: {}: failed {}, skipped {}", KEY, some(pre.failed), some(pre.skipped));
            }
            if (verify) verify(gate);
            if (over) update(file, game, files, list, usable, pre, seen);
        }

        /** Writes the list for the next start when this one was different enough. */
        private void update(Path file, String game, Map<String, String> files, ClassList list, boolean[] usable, Preloader pre, Queue<String> seen) throws Throwable {
            Set<String> hold = new HashSet<>(), known = new HashSet<>();
            List<String> kept = new ArrayList<>();
            int gone = 0;
            if (list != null) {
                for (int i = 0; i < list.size(); i++) {
                    if (!usable[i]) {
                        gone++;
                        continue;
                    }
                    kept.add(list.names[i]);
                    known.add(list.names[i]);
                    if (list.held[i]) hold.add(list.names[i]);
                }
            }
            int bad = 0;
            if (pre != null) {
                hold.addAll(pre.failed);
                hold.addAll(pre.skipped);
                bad = pre.failed.size() + pre.skipped.size();
            }
            List<String> order = new ArrayList<>();
            for (String n : seen) if (known.add(n)) order.add(n);
            int fresh = order.size();
            if (list != null && gone == 0 && bad == 0 && fresh < REWRITE_FROM) return;
            order.addAll(kept);                       // classes nobody loaded ahead this time come first the next time
            ClassList now = ClassList.build(game, order, loader, loader::getLoadedClass, files, c -> c.getModule().getName(), hold, Background::fromFile);
            now.write(file);
            LOGGER.info("Bons and Furious: {} recorded the classes of this start ({} new, {} dropped, list now {}); the next start loads them ahead on spare processor cores",
                    KEY, fresh, gone, now.size());
        }

        /** A parent class of another loader: true when it comes from a file, false when some mod defined it while running. */
        private static boolean fromFile(Class<?> c) {
            ClassLoader l = c.getClassLoader();
            if (l == null || l == ClassLoader.getPlatformClassLoader()) return true;
            try {
                return l.getResource(c.getName().replace('.', '/') + ".class") != null;
            } catch (RuntimeException e) {
                return false;
            }
        }

        /** Every module of the game layer with the name, size and date of its file. */
        private Map<String, String> files() {
            Map<String, String> out = new HashMap<>();
            for (ResolvedModule m : StartPreload.class.getModule().getLayer().configuration().modules()) {
                String id = ClassList.UNKNOWN;
                try {
                    URI at = m.reference().location().orElseThrow();
                    Path p = Path.of(at);
                    if (p.getFileSystem() instanceof UnionFileSystem u) p = u.getPrimaryPath();
                    BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
                    id = p.getFileName() + "|" + a.size() + "|" + a.lastModifiedTime().toMillis();
                    if (id.indexOf('\n') >= 0 || id.indexOf('\t') >= 0) id = ClassList.UNKNOWN;
                } catch (Exception e) {
                    LOGGER.debug("Bons and Furious: {}: no file found for module {} ({})", KEY, m.name(), e.toString());
                }
                out.put(m.name(), id);
            }
            return out;
        }

        private void verify(MixinGate gate) {
            LOGGER.info("Bons and Furious: {} VERIFY {}: {} classes answered by the gate, {} sent to Mixin, {} contradictions {}; {} setup steps one after another", KEY,
                    gate.contradictions.sum() == 0 ? "OK" : "FAILED", gate.answered.sum(), gate.passed.sum(), gate.contradictions.sum(), gate.contradicting(), InOrder.STEPS.sum());
        }

        private static String some(Set<String> names) {
            return names.stream().sorted().limit(60).toList() + (names.size() > 60 ? " and " + (names.size() - 60) + " more" : "");
        }
    }
}
