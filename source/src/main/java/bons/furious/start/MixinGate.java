package bons.furious.start;

import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.api.NamedPath;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.MixinLaunchPlugin;
import org.spongepowered.asm.launch.MixinLaunchPluginLegacy;
import org.spongepowered.asm.service.modlauncher.ModLauncherClassTracker;

/**
 * start_class_preload, part 2 of 5: stands in front of Mixin's launch plugin once Mixin has prepared every mixin config.
 *
 * Mixin 0.8.7 handles one class at a time: its launch plugin holds one lock for every class the game loads, also for the
 * nineteen of twenty classes it then does nothing with. A class that is no mixin target (nor an outer class of one), lies in
 * no mixin package and is known to no coprocessor gets nothing from Mixin; for such a class the gate gives Mixin's own
 * answer ("not changed") from one name index and without that lock. Every other class goes to the original plugin unchanged.
 *
 * Preload threads never wait for Mixin's lock and never enter Mixin: what they may not do ends in {@link Skip}, and the class
 * is left for the game to load. That rules out a deadlock between them and a thread that holds Mixin's lock and needs a class.
 *
 * Verify mode asks the original as well for every class the gate answers on a game thread and counts contradictions.
 *
 * Ported to 1.21.1: Mixin 0.8.7 (the Fabric build that NeoForge ships) under ModLauncher 11; its plugin has one more
 * getClassNode method, which is handed on like the others.
 */
public final class MixinGate extends MixinLaunchPlugin {
    /** The plugin of Mixin 0.8.7 under ModLauncher 11: a small subclass of the "legacy" one, which holds all the code and fields. */
    static final Class<?> PLUGIN = MixinLaunchPlugin.class;
    static final String LOADING = "classloading", FRAMES = "computing_frames";
    private static final String OURS = "bons.furious.mixin.start_class_preload.";

    /**
     * Ends the loading of a class on a preload thread. An Error, not an Exception: a class transformer that catches
     * exceptions, logs them and lets the class through unfinished must not swallow it.
     */
    static final class Skip extends Error {
        private static final long serialVersionUID = 1L;

        Skip(String name) {
            super(name, null, false, false);
        }
    }

    final LongAdder answered = new LongAdder(), passed = new LongAdder(), contradictions = new LongAdder();
    private final StringBuffer contradicting = new StringBuffer();
    private final MixinLaunchPluginLegacy original;
    private final ModLauncherClassTracker tracker;
    private final Set<String> busy;              // class names Mixin may have work for
    private final Set<String> packages;          // mixin packages, each ending in '.'
    private final Set<String> transformed;       // internal names of the classes other transformers change (coremods)
    private final List<?> configs;
    private final int configCount;
    private final boolean verify;
    private volatile boolean open = true;
    private volatile Queue<String> seen;         // names the game's own threads load, while the start is recorded

    private MixinGate(MixinLaunchPluginLegacy original, ModLauncherClassTracker tracker, Set<String> busy, Set<String> packages,
                      Set<String> transformed, List<?> configs, boolean verify) {
        this.original = original;
        this.tracker = tracker;
        this.busy = busy;
        this.packages = packages;
        this.transformed = transformed;
        this.configs = configs;
        this.configCount = configs.size();
        this.verify = verify;
    }

    /**
     * Waits until Mixin has prepared all configs and finished the first class (it holds its lock until then), builds the
     * index and takes the plugin's place. Throws when anything looks different from Mixin 0.8.7 / ModLauncher 11, and when our
     * own mixin into loader (the one that lines up the setup steps of the mods) is not among the prepared ones.
     */
    static MixinGate install(boolean verify, String loader) throws ReflectiveOperationException {
        Object handler = get(Launcher.INSTANCE, Launcher.class, "launchPlugins");
        Object store = get(Launcher.INSTANCE, Launcher.class, "transformStore");
        Set<String> transformed = get(store, store.getClass(), "classNeedsTransforming");
        ILaunchPluginService plugin = MixinGate.<Map<String, ILaunchPluginService>>get(handler, handler.getClass(), "plugins").get("mixin");
        if (plugin == null || plugin.getClass() != PLUGIN) throw new IllegalStateException("Mixin's launch plugin is " + plugin);
        MixinLaunchPluginLegacy original = (MixinLaunchPluginLegacy) plugin;
        List<Object> processors = get(original, MixinLaunchPluginLegacy.class, "processors");
        synchronized (processors) {
            if (processors.size() != 2) throw new IllegalStateException("Mixin's processors are " + processors);
            Object handling = processors.get(0);
            if (!handling.getClass().getName().equals("org.spongepowered.asm.service.modlauncher.MixinTransformationHandler"))
                throw new IllegalStateException("Mixin's first processor is " + handling);
            ModLauncherClassTracker tracker = (ModLauncherClassTracker) processors.get(1);
            Object transformer = get(handling, handling.getClass(), "transformer");
            Object processor = get(transformer, transformer.getClass(), "processor");
            List<Object> configs = get(processor, processor.getClass(), "configs");
            if (configs.isEmpty()) throw new IllegalStateException("Mixin has no configs yet");
            Set<String> busy = new HashSet<>(), packages = new HashSet<>();
            boolean lined = false;
            for (Object config : configs) {
                Map<String, ?> mapping = get(config, config.getClass(), "mixinMapping");
                for (String target : mapping.keySet()) {
                    busy.add(target);
                    for (int i = target.indexOf('$'); i > 0; i = target.indexOf('$', i + 1)) busy.add(target.substring(0, i));
                }
                String p = getOrNull(config, config.getClass(), "mixinPackage");
                if (p != null && !p.isEmpty()) {
                    if (!p.endsWith(".")) throw new IllegalStateException("mixin package " + p);
                    packages.add(p);
                }
                if (OURS.equals(p) && mapping.containsKey(loader)) lined = true;
            }
            if (!lined) throw new IllegalStateException("no mixin of ours into " + loader);
            for (Object c : (Collection<?>) get(processor, processor.getClass(), "coprocessors")) {
                switch (c.getClass().getSimpleName()) {
                    case "MixinCoprocessorPassthrough" -> busy.addAll(get(c, c.getClass(), "loadable"));
                    case "MixinCoprocessorSyntheticInner" -> busy.addAll(get(c, c.getClass(), "syntheticInnerClasses"));
                    case "MixinCoprocessorAccessor" -> busy.addAll(MixinGate.<Map<String, ?>>get(c, c.getClass(), "accessorMixins").keySet());
                    case "MixinCoprocessorNestHost" -> { }        // hosts of targets: covered by the outer names above
                    default -> throw new IllegalStateException("Mixin coprocessor " + c.getClass().getName());
                }
            }
            MixinGate gate = new MixinGate(original, tracker, busy, packages, transformed, configs, verify);
            // other code that finds the gate as "Mixin's plugin" and looks into it sees the original's own objects
            for (Field f : MixinLaunchPluginLegacy.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(gate, f.get(original));
            }
            // read again under the lock: another mod may have put a new map there meanwhile
            Map<String, ILaunchPluginService> plugins = get(handler, handler.getClass(), "plugins");
            if (plugins.get("mixin") != original) throw new IllegalStateException("Mixin's launch plugin changed");
            plugins.put("mixin", gate);      // replaces the value of a key that exists: safe while other threads iterate
            return gate;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getOrNull(Object owner, Class<?> declaring, String field) throws ReflectiveOperationException {
        Field f = declaring.getDeclaredField(field);
        f.setAccessible(true);
        return (T) f.get(owner);
    }

    private static <T> T get(Object owner, Class<?> declaring, String field) throws ReflectiveOperationException {
        T value = getOrNull(owner, declaring, field);
        if (value == null) throw new IllegalStateException(declaring.getName() + "." + field + " is null");
        return value;
    }

    /** Mixin has nothing to do for a class of this name. */
    boolean isFree(String name) {
        if (busy.contains(name) || name.startsWith("org.spongepowered.asm.synthetic.")) return false;
        for (int i = name.indexOf('.'); i > 0; i = name.indexOf('.', i + 1)) {
            if (packages.contains(name.substring(0, i + 1))) return false;
        }
        return true;
    }

    /** A class a preload thread may load by itself: nothing for Mixin and nothing for a coremod. */
    boolean loadable(String name) {
        return isFree(name) && !transformed.contains(name.replace('.', '/'));
    }

    /** False for good once another config turned up after the index was built. */
    boolean isOpen() {
        if (open && configs.size() != configCount) open = false;
        return open;
    }

    void record(Queue<String> into) {
        seen = into;
    }

    String contradicting() {
        return contradicting.toString();
    }

    private static boolean preloading() {
        return Thread.currentThread() instanceof Preloader.Worker;
    }

    /** What ModLauncher hands over for a class without a file: Mixin may generate it now. Real classes have access flags. */
    private static boolean withoutFile(ClassNode node) {
        return node == null || node.access == 0 && node.methods.isEmpty() && node.fields.isEmpty();
    }

    @Override
    public EnumSet<Phase> handlesClass(Type type, boolean isEmpty, String reason) {
        boolean loading = LOADING.equals(reason), ours = !isEmpty && (loading || FRAMES.equals(reason)) && isOpen();
        if (preloading()) {
            String name = type.getClassName();
            if (!ours || transformed.contains(type.getInternalName()) || loading && !isFree(name)) throw new Skip(name);
        } else if (!ours) {
            return original.handlesClass(type, isEmpty, reason);
        }
        return tracker.handlesClass(type, false, reason);       // Mixin's other processor votes the same constant for every class with a file
    }

    @Override
    public int processClassWithFlags(Phase phase, ClassNode node, Type type, String reason) {
        String name = type.getClassName();
        boolean loading = LOADING.equals(reason);
        if (preloading()) {
            if (phase != Phase.AFTER || withoutFile(node) || !isOpen()) throw new Skip(name);
            if (loading) tracker.processClass(phase, node, type, reason);
            return 0;
        }
        if (phase != Phase.AFTER || !loading && !FRAMES.equals(reason) || withoutFile(node) || !isFree(name) || !isOpen()) {
            passed.increment();
            return original.processClassWithFlags(phase, node, type, reason);
        }
        answered.increment();
        if (loading) {
            Queue<String> q = seen;
            if (q != null) q.add(name);
        }
        if (verify) {
            int flags = original.processClassWithFlags(phase, node, type, reason);
            if (flags != 0) {
                contradictions.increment();
                if (contradicting.length() < 2000) contradicting.append(name).append(' ');
            }
            return flags;
        }
        if (loading) tracker.processClass(phase, node, type, reason);
        return 0;
    }

    /** The audit trail notes the mixins applied to a class (crash reports print them): only classes that go to Mixin have any. */
    @Override
    public void customAuditConsumer(String className, Consumer<String[]> consumer) {
        if (preloading() || !verify && isOpen() && isFree(className)) return;
        original.customAuditConsumer(className, consumer);
    }

    // everything else is the original's

    @Override
    public String name() {
        return original.name();
    }

    @Override
    public EnumSet<Phase> handlesClass(Type type, boolean isEmpty) {
        return original.handlesClass(type, isEmpty);
    }

    @Override
    public boolean processClass(Phase phase, ClassNode node, Type type) {
        return original.processClass(phase, node, type);
    }

    @Override
    public boolean processClass(Phase phase, ClassNode node, Type type, String reason) {
        return original.processClass(phase, node, type, reason);
    }

    @Override
    @Deprecated
    public void addResource(Path resource, String name) {
        original.addResource(resource, name);
    }

    @Override
    public void offerResource(Path resource, String name) {
        original.offerResource(resource, name);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void addResources(List resources) {
        original.addResources(resources);
    }

    @Override
    public <T> T getExtension() {
        return original.getExtension();
    }

    @Override
    public void initializeLaunch(ITransformerLoader loader, NamedPath[] paths) {
        original.initializeLaunch(loader, paths);
    }

    @Override
    public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException {
        return original.getClassNode(name);
    }

    @Override
    public ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, IOException {
        return original.getClassNode(name, runTransformers);
    }

    @Override
    public ClassNode getClassNode(String name, boolean runTransformers, int readerFlags) throws ClassNotFoundException, IOException {
        return original.getClassNode(name, runTransformers, readerFlags);
    }

    /** For the unit test: a gate over a given index. */
    static MixinGate forTest(MixinLaunchPluginLegacy original, ModLauncherClassTracker tracker, Set<String> busy, Set<String> packages, Set<String> transformed,
                             List<?> configs, boolean verify) {
        return new MixinGate(original, tracker, busy, packages, transformed, configs, verify);
    }

    static Queue<String> newRecord() {
        return new ConcurrentLinkedQueue<>();
    }
}
