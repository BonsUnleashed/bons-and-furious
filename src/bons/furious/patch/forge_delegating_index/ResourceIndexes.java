package bons.furious.patch.forge_delegating_index;

import com.mojang.logging.LogUtils;
import cpw.mods.niofs.union.UnionFileSystem;
import java.lang.reflect.Field;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.resource.PathPackResources;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Bons and Furious switch forge_delegating_resource_index (Forge 47.4.28 on Minecraft 1.20.1, client; since 1.1.3). SRG member
 * names. No Forge code here.
 *
 * What Forge does. All mod files' assets form one pack, DelegatingPackResources "mod_resources". Its getResource (m_214146_) asks
 * every mod file that has the namespace, one after another, until one has the file. A mod file builds a path inside its jar and
 * looks it up. For a mod's own namespace that is one or two mod files; for "minecraft" it is every mod that adds or replaces
 * anything there, and most lookups in that namespace find nothing in any of them.
 *
 * What the switch does. Forge's own candidate list is fetched as before. When it holds at least MIN_PACKS mod files that can be
 * indexed, the files and folders of that namespace are read once from those mod files (path -> the mod files that have it, in
 * Forge's order), and Forge's loop gets only the mod files that have the asked path, plus every pack that could not be indexed,
 * all in Forge's order. The loop itself and the mod file that answers stay Forge's: which pack wins, the file it opens, a null
 * answer and any other mod's change to either are untouched. The index only leaves out mod files whose answer is known to be
 * null, so a path it lists too much costs one question and changes nothing.
 *
 * Forge's full list is used when: the pack type is not CLIENT_RESOURCES; the path is not plain (empty, a leading, trailing or
 * double '/', a "." or ".." part, a character outside [a-z0-9/._-]); the namespace has fewer than MIN_PACKS indexable mod files.
 * A pack is always asked when: it is not exactly Forge's mod-file pack (ResourcePackLoader$1); its mod file is a folder (files
 * can appear later) or not a jar in Forge's union file system; that file system has a path filter other than the one Forge gives
 * every mod jar, which accepts everything; Fusion gave it an overrides folder; reading its folder failed. The switch steps aside when a mixin of an unknown mod is applied to Forge's mod-file packs.
 *
 * The mod files are open jars and the pack objects live as long as the game, so an index is kept per namespace and used again by
 * the DelegatingPackResources of the next reload when its candidates are the same pack objects in the same order.
 *
 * -Dbons_and_furious.delegatingResourceIndex=false switches it off at run time; .minPacks=N changes MIN_PACKS.
 * -Dbons_and_furious.delegatingResourceIndex.verify=true (verification runs): every pack the index leaves out is asked as well and
 * must answer null; differences are logged and counted, a summary is printed at exit.
 */
public final class ResourceIndexes {
    static final String KEY = "forge_delegating_resource_index";
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.delegatingResourceIndex", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.delegatingResourceIndex.verify");
    /** Fewer indexable mod files than this are asked one by one, as Forge does: a question is short, an index has to be read. */
    public static final int MIN_PACKS = Integer.getInteger("bons_and_furious.delegatingResourceIndex.minPacks", 8);
    /** Offline proof only (false in the game): there is no Mixin environment to ask about the other mods. */
    public static volatile boolean offline;
    /** Lookups answered through an index, packs they did not ask, packs asked again by the verification, their non-null answers. */
    public static final LongAdder LOOKUPS = new LongAdder(), SKIPPED = new LongAdder(), VERIFIED = new LongAdder(), DIFFERENCES = new LongAdder();
    static final String MOD_FILE_PACK = "net.minecraftforge.resource.ResourcePackLoader$1";
    static final String FORGE_PACK = "net.minecraftforge.resource.PathPackResources";
    static final String FUSION = "com.supermartijn642.fusion.mixin.forge.ForgePathPackResourcesMixin";
    static final String FUSION_FIELD = "overridesFolderName";
    /** The path filter Forge's mod locators give every mod jar (AbstractModProvider.createMod): it accepts everything. */
    static final String FORGE_FILTER = "net.minecraftforge.fml.loading.moddiscovery.AbstractModProvider$$Lambda";
    /** Mixins on Forge's mod-file packs that keep "null when the file does not exist" (guarded by audit lines in the catalog). */
    static final Set<String> KNOWN = Set.of("org.embeddedt.modernfix.common.mixin.perf.resourcepacks.ForgePathPackResourcesMixin", FUSION);
    /** namespace -> the last index built for it, for the next reload's DelegatingPackResources. */
    private static final Map<String, NamespaceIndex> KEPT = new ConcurrentHashMap<>();
    private static final NamespaceIndex NONE = new NamespaceIndex(new PackResources[0], null, null);

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": lookups " + LOOKUPS.sum()
                    + ", packs not asked " + SKIPPED.sum() + ", of them asked again " + VERIFIED.sum() + ", differences " + DIFFERENCES.sum())));
        }
    }

    /** What the switch found out about its neighbours, once, at the first namespace with enough packs. */
    private static final class Neighbours {
        static final Field OVERRIDES;
        static final String WHY_NOT;

        static {
            Field field = null;
            String why = null;
            try {
                boolean fusion = false;
                for (String target : offline ? List.<String>of() : List.of(FORGE_PACK, MOD_FILE_PACK)) {
                    for (IMixinInfo m : Mixins.getMixinsForClass(target)) {
                        String name = m.getClassName();
                        if (name.equals(FUSION)) fusion = true;
                        if (!KNOWN.contains(name) && !name.startsWith("bons.furious.")) why = name + " changes how mod files answer and was not tested with this switch";
                    }
                }
                try {
                    field = PathPackResources.class.getDeclaredField(FUSION_FIELD);
                    field.setAccessible(true);
                } catch (NoSuchFieldException e) {
                    if (fusion) why = "Fusion's overrides folder cannot be read";
                }
            } catch (Throwable t) {
                why = "its check of the other mods failed (" + t + ")";
            }
            OVERRIDES = field;
            WHY_NOT = why;
            if (why != null) LOGGER.info("Bons and Furious: {} steps aside: {}; mod_resources asks every mod file as Forge does", KEY, why);
        }
    }

    /** One namespace: the packs it was built from (identity, in order), path -> packs to ask, the packs to ask for any other path. */
    private static final class NamespaceIndex {
        final PackResources[] packs;
        final Map<String, List<PackResources>> byPath;
        final List<PackResources> always;

        NamespaceIndex(PackResources[] packs, Map<String, List<PackResources>> byPath, List<PackResources> always) {
            this.packs = packs;
            this.byPath = byPath;
            this.always = always;
        }

        boolean builtFrom(List<PackResources> candidates) {
            if (candidates.size() != this.packs.length) return false;
            int i = 0;
            for (PackResources p : candidates) if (p != this.packs[i++]) return false;
            return true;
        }
    }

    /** Per DelegatingPackResources, whose candidate lists never change: namespace -> its index, or NONE. */
    private final Map<String, NamespaceIndex> namespaces = new ConcurrentHashMap<>();

    /** The answer of DelegatingPackResources.getCandidatePacks(type, location), without the mod files that do not have the file. */
    public List<PackResources> filter(List<PackResources> candidates, PackType type, ResourceLocation location) {
        if (!enabled || candidates == null || type != PackType.CLIENT_RESOURCES || candidates.size() < MIN_PACKS) return candidates;
        String path = location.m_135815_();
        if (!plain(path)) return candidates;
        String namespace = location.m_135827_();
        NamespaceIndex index = this.namespaces.get(namespace);
        if (index == null) {
            index = index(namespace, candidates);
            this.namespaces.put(namespace, index);
        }
        if (index == NONE) return candidates;
        List<PackResources> found = index.byPath.get(path);
        if (found == null) found = index.always;
        LOOKUPS.increment();
        SKIPPED.add(candidates.size() - found.size());
        if (VERIFY) verify(candidates, found, type, location);
        return found;
    }

    /** One or more non-empty parts of [a-z0-9._-] joined by single '/', none of them "." or "..". */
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

    private static NamespaceIndex index(String namespace, List<PackResources> candidates) {
        if (Neighbours.WHY_NOT != null) return NONE;
        synchronized (KEPT) {
            NamespaceIndex kept = KEPT.get(namespace);
            if (kept != null && kept.builtFrom(candidates)) return kept.byPath == null ? NONE : kept;
            NamespaceIndex built = build(namespace, candidates);
            KEPT.put(namespace, built);
            return built.byPath == null ? NONE : built;
        }
    }

    private static NamespaceIndex build(String namespace, List<PackResources> candidates) {
        long start = System.nanoTime();
        PackResources[] packs = candidates.toArray(new PackResources[0]);
        Path[] folders = new Path[packs.length];
        int indexable = 0;
        for (int i = 0; i < packs.length; i++) if ((folders[i] = folder(packs[i], namespace)) != null) indexable++;
        if (indexable < MIN_PACKS) {
            LOGGER.info("Bons and Furious: {} asks the mod files of the namespace {} as Forge does: {} of {} can be indexed", KEY, namespace, indexable, packs.length);
            return new NamespaceIndex(packs, null, null);
        }
        List<Set<String>> contents = new ArrayList<>(packs.length);   // null = always ask
        for (int i = 0; i < packs.length; i++) {
            Set<String> paths = null;
            if (folders[i] != null) {
                try {
                    paths = new java.util.HashSet<>();
                    read(folders[i], "", paths);
                } catch (Exception e) {   // the folder is missing or unreadable: this pack keeps being asked
                    paths = null;
                }
            }
            contents.add(paths);
        }
        List<PackResources> always = new ArrayList<>();
        for (int i = 0; i < packs.length; i++) if (contents.get(i) == null) always.add(packs[i]);
        Map<String, List<PackResources>> byPath = new HashMap<>();
        Map<List<PackResources>, List<PackResources>> same = new HashMap<>();   // equal lists once (packs compare by identity)
        for (Set<String> paths : contents) {
            if (paths == null) continue;
            for (String path : paths) {
                if (byPath.containsKey(path)) continue;
                List<PackResources> ask = new ArrayList<>(2);
                for (int i = 0; i < packs.length; i++) if (contents.get(i) == null || contents.get(i).contains(path)) ask.add(packs[i]);
                byPath.put(path, same.computeIfAbsent(List.copyOf(ask), k -> k));
            }
        }
        LOGGER.info("Bons and Furious: {} found {} files and folders of the namespace {} in {} mod files in {} ms ({} packs are always asked){}", KEY,
                byPath.size(), namespace, packs.length - always.size(), (System.nanoTime() - start) / 1000000L, always.size(), VERIFY ? " - verification on" : "");
        return new NamespaceIndex(packs, byPath, List.copyOf(always));
    }

    /** assets/namespace inside the pack's jar, or null when the pack has to be asked every time. */
    private static Path folder(PackResources pack, String namespace) {
        try {
            if (pack == null || !MOD_FILE_PACK.equals(pack.getClass().getName())) return null;
            PathPackResources modFile = (PathPackResources) pack;
            if (Neighbours.OVERRIDES != null && Neighbours.OVERRIDES.get(modFile) != null) return null;
            if (!Files.isRegularFile(modFile.getSource())) return null;
            Path folder = ((ModFilePack) modFile).bons$resolve(PackType.CLIENT_RESOURCES.m_10305_(), namespace);
            if (!(folder.getFileSystem() instanceof UnionFileSystem union) || !Files.isRegularFile(union.getPrimaryPath())) return null;
            Object filter = union.getFilesystemFilter();
            return filter == null || filter.getClass().getName().startsWith(FORGE_FILTER) ? folder : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Every file and folder below {@code folder}: Files.exists, which decides Forge's answer, is true for both. */
    private static void read(Path folder, String prefix, Set<String> paths) throws java.io.IOException {
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
                paths.add(prefix + name);
                if (Files.isDirectory(entry)) read(entry, prefix + name + "/", paths);
            }
        }
    }

    private static void verify(List<PackResources> candidates, List<PackResources> found, PackType type, ResourceLocation location) {
        for (PackResources p : candidates) {
            if (found.contains(p)) continue;
            VERIFIED.increment();
            if (p.m_214146_(type, location) == null) continue;
            DIFFERENCES.increment();
            if (DIFFERENCES.sum() <= 20) LOGGER.warn("Bons and Furious: {} left out {}, which has {}", KEY, p.m_5542_(), location);
        }
    }

    /** Forge's protected PathPackResources.resolve (a mod-file pack overrides it: a path inside its jar). */
    public interface ModFilePack {
        Path bons$resolve(String... paths);
    }
}
