package bons.furious.patch.forge_delegating_index;

import bons.pure.terrain.MixinCensus;
import com.mojang.logging.LogUtils;
import cpw.mods.niofs.union.UnionFileSystem;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.FallbackResourceManager;
import net.minecraft.server.packs.resources.IoSupplier;
import org.slf4j.Logger;

/**
 * Bons and Furious switch forge_delegating_resource_index (Minecraft 1.21.1 with NeoForge 21.1, client; since 1.1.3). No Minecraft or
 * NeoForge code here.
 *
 * What the game does. NeoForge makes every mod file a resource pack of its own: a PathPackResources over the root of its jar
 * (ResourcePackLoader.createPackForMod). A namespace's FallbackResourceManager asks the packs that have the namespace one after
 * another, from the last to the first, until one has the file. A mod file builds a path inside its jar and looks it up. For a mod's own
 * namespace that is one or two mod files; for "minecraft" it is every mod that adds or replaces anything there, and most lookups in
 * that namespace find nothing in any of them. A file that is found has its .mcmeta looked for in the same way.
 *
 * What the switch does. When a namespace has at least MIN_PACKS mod files that can be indexed, the files and folders of that
 * namespace are read once from those mod files (path -> the mod files that have it). The game's walk goes over all packs as before,
 * but a mod file that is known not to have the asked path is not asked: its answer, null, is given for it. Every other pack is asked
 * as always. So which pack wins, the file it opens, an empty answer, the packs' filters and any other mod's change to them are
 * untouched. The index only leaves out questions whose answer is known to be null, so a path it lists too much costs one question
 * and changes nothing.
 *
 * All packs are asked when: the pack type is not CLIENT_RESOURCES; the path is not plain (empty, a leading, trailing or double '/', a
 * "." or ".." part, a character outside [a-z0-9/._-]): the game writes a line in the log for those; the namespace is not the
 * manager's own; it has fewer than MIN_PACKS indexable mod files. A pack is always asked when: it is not exactly a PathPackResources
 * (zipped resource packs, packs with overlays, generated packs); its root is not in a jar in securejarhandler's union file system (a
 * folder, where files can appear later); that file system has a path filter; reading its folder failed; it came to the manager after
 * the index was made. The switch steps aside when a mixin nobody read is applied to one of the two classes. Read are ModernFix's (it
 * keeps a cache object in the pack and does not touch the lookup) and ElysiumAPI's (it turns the answer of a pack into null for assets
 * a pack hides, so a pack without the file answers null with it as well).
 *
 * The mod jars stay open as long as the game, so the names read from them are kept and used again after a resource reload, which makes
 * new pack objects over the same jars.
 *
 * Ported to 1.21.1: Forge kept all mod files in one DelegatingPackResources and the switch gave its loop a shorter list; that class is
 * gone, the loop over the mod files is the game's own now, and the switch answers for a mod file inside it.
 *
 * -Dbons_and_furious.delegatingResourceIndex=false switches it off at run time; .minPacks=N changes MIN_PACKS.
 * -Dbons_and_furious.delegatingResourceIndex.verify=true (verification runs): every pack the index leaves out is asked as well and
 * must answer null; differences are logged and counted, the pack's own answer is used, a summary is printed at exit.
 */
public final class ResourceIndexes {
    static final String KEY = "forge_delegating_resource_index";
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.delegatingResourceIndex", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.delegatingResourceIndex.verify");
    /** Fewer indexable mod files than this are asked one by one, as the game does: a question is short, an index has to be read. */
    public static final int MIN_PACKS = Integer.getInteger("bons_and_furious.delegatingResourceIndex.minPacks", 8);
    /** Offline proof only (false in the game): there is no Mixin environment to ask about the other mods. */
    public static volatile boolean offline;
    /** Verification: packs asked although the index left them out, and those of them that had the file. */
    public static final LongAdder VERIFIED = new LongAdder(), DIFFERENCES = new LongAdder();
    /** Mixins on the two classes that keep "null when the pack does not have the file" (guarded by audit lines in the catalog). */
    static final Set<String> KNOWN = Set.of("org.embeddedt.modernfix.common.mixin.perf.resourcepacks.PathPackResourcesMixin",
            "net.jadenxgamer.elysium_api.impl.mixin.client.FallbackResourceManagerMixin");
    /** The files and folders of one namespace in one mod file, for the managers of the next reload. Guarded by this class's lock. */
    private static final Map<Folder, List<String>> CONTENTS = new HashMap<>();
    /** Ask every pack. */
    public static final Packs ALL = new Packs(new ReferenceOpenHashSet<>(), new PackResources[0]);

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": packs left out and asked again "
                    + VERIFIED.sum() + ", differences " + DIFFERENCES.sum())));
        }
    }

    private ResourceIndexes() {
    }

    /** The root of a PathPackResources. */
    public interface RootedPack {
        Path bons$packRoot();
    }

    private record Folder(Path root, String namespace) {
    }

    /** For one path: the mod files whose names were read, and those of them that have the path. */
    public static final class Packs {
        private final ReferenceOpenHashSet<PackResources> read;
        private final PackResources[] have;

        Packs(ReferenceOpenHashSet<PackResources> read, PackResources[] have) {
            this.read = read;
            this.have = have;
        }

        /** False only for a mod file that does not have the path. */
        public boolean asks(PackResources pack) {
            for (PackResources p : this.have) if (p == pack) return true;
            return !this.read.contains(pack);
        }
    }

    /** One namespace manager's index: how many packs it had, path -> the packs to ask, the packs to ask for any other path. */
    public static final class Index {
        private final int entries;
        private final Map<String, Packs> byPath;
        private final Packs others;

        Index(int entries, Map<String, Packs> byPath, Packs others) {
            this.entries = entries;
            this.byPath = byPath;
            this.others = others;
        }

        public int entries() {
            return this.entries;
        }

        public Packs packs(String path) {
            if (this.others == ALL || !plain(path)) return ALL;
            Packs packs = this.byPath.get(path);
            return packs != null ? packs : this.others;
        }
    }

    /** What the switch found out about its neighbours, once, at the first namespace with enough packs. */
    private static final class Neighbours {
        static final String WHY_NOT;

        static {
            String why = null;
            if (!offline) {
                try {
                    for (Class<?> type : new Class<?>[] {FallbackResourceManager.class, PathPackResources.class}) {
                        String who = MixinCensus.unknown(type, KNOWN);
                        if (who != null && why == null) why = who + " changes " + type.getSimpleName() + " and was not tested with this switch";
                    }
                } catch (LinkageError | RuntimeException e) {
                    why = "its check of the other mods failed (" + e + ")";
                }
            }
            WHY_NOT = why;
            if (why != null) LOGGER.info("Bons and Furious: {} steps aside: {}; every mod file is asked as the game does", KEY, why);
        }
    }

    /** One or more non-empty parts of [a-z0-9._-] joined by single '/', none of them "." or "..": what FileUtil.decomposePath accepts. */
    public static boolean plain(String path) {
        int length = path.length(), start = 0;
        for (int i = 0; i <= length; i++) {
            char c = i == length ? '/' : path.charAt(i);
            if (c == '/') {
                int part = i - start;
                if (part == 0 || part == 1 && path.charAt(start) == '.' || part == 2 && path.charAt(start) == '.' && path.charAt(start + 1) == '.') return false;
                start = i + 1;
            } else if ((c < 'a' || c > 'z') && (c < '0' || c > '9') && c != '_' && c != '.' && c != '-') {
                return false;
            }
        }
        return true;
    }

    /** The index of a manager that has this many entries now. The caller holds this class's lock. */
    public static Index index(FallbackResourceManager manager, String namespace, int entries) {
        Index none = new Index(entries, Map.of(), ALL);
        if (Neighbours.WHY_NOT != null) return none;
        long start = System.nanoTime();
        List<PackResources> packs = manager.listPacks().toList();
        List<Folder> folders = new ArrayList<>(packs.size());   // null = always ask
        int indexable = 0;
        for (PackResources pack : packs) {
            Folder folder = folder(pack, namespace);
            folders.add(folder);
            if (folder != null) indexable++;
        }
        if (indexable < MIN_PACKS) {
            LOGGER.debug("Bons and Furious: {} asks the mod files of the namespace {} as the game does: {} of {} packs can be indexed", KEY, namespace, indexable, packs.size());
            return none;
        }
        boolean fresh = false;
        ReferenceOpenHashSet<PackResources> read = new ReferenceOpenHashSet<>();
        Map<String, List<Integer>> owners = new HashMap<>();
        for (int i = 0; i < folders.size(); i++) {
            Folder folder = folders.get(i);
            if (folder == null) continue;
            List<String> paths = CONTENTS.get(folder);
            if (paths == null) {
                paths = new ArrayList<>();
                try {
                    read(folder.root.resolve(PackType.CLIENT_RESOURCES.getDirectory()).resolve(namespace), "", paths);
                } catch (Exception e) {   // the folder is unreadable: this pack keeps being asked
                    continue;
                }
                CONTENTS.put(folder, paths);
                fresh = true;
            }
            read.add(packs.get(i));
            for (String path : paths) owners.computeIfAbsent(path, k -> new ArrayList<>(1)).add(i);
        }
        Map<String, Packs> byPath = new HashMap<>(owners.size() * 2);
        Map<List<Integer>, Packs> same = new HashMap<>();   // equal lists of packs once
        for (Map.Entry<String, List<Integer>> e : owners.entrySet()) {
            byPath.put(e.getKey(), same.computeIfAbsent(e.getValue(), l -> new Packs(read, l.stream().map(packs::get).toArray(PackResources[]::new))));
        }
        if (fresh) {
            LOGGER.info("Bons and Furious: {} found {} files and folders of the namespace {} in {} mod files in {} ms ({} packs are always asked){}", KEY,
                    byPath.size(), namespace, read.size(), (System.nanoTime() - start) / 1000000L, packs.size() - read.size(), VERIFY ? " - verification on" : "");
        }
        return new Index(entries, byPath, new Packs(read, new PackResources[0]));
    }

    /** The namespace's folder in the pack's jar, or null when the pack has to be asked every time. */
    private static Folder folder(PackResources pack, String namespace) {
        try {
            if (pack.getClass() != PathPackResources.class || !((Object) pack instanceof RootedPack rooted)) return null;
            Path root = rooted.bons$packRoot();
            if (!(root.getFileSystem() instanceof UnionFileSystem union) || union.getFilesystemFilter() != null || !Files.isRegularFile(union.getPrimaryPath())) return null;
            return new Folder(root, namespace);
        } catch (Exception e) {
            return null;
        }
    }

    /** Every file and folder below {@code folder}: Files.exists, which decides the pack's answer, is true for both. */
    private static void read(Path folder, String prefix, List<String> paths) throws IOException {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
                paths.add(prefix + name);
                if (Files.isDirectory(entry)) read(entry, prefix + name + "/", paths);
            }
        }
    }

    /** Verification: the answer of a pack the index left out. */
    public static IoSupplier<InputStream> compared(PackResources pack, ResourceLocation location, IoSupplier<InputStream> answer) {
        VERIFIED.increment();
        if (answer != null) {
            DIFFERENCES.increment();
            if (DIFFERENCES.sum() <= 20) LOGGER.warn("Bons and Furious: {} left out {}, which has {}", KEY, pack.packId(), location);
        }
        return answer;
    }
}
