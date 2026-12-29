package bons.furious.start;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * start_class_preload, part 3 of 5: the classes one start of the game loaded, in the order the game asked for them. Each entry names the mod
 * file it came from (with its size and date) and its parent class and interfaces, so that after a mod update only the entries
 * of that file, and classes built on them, are left out.
 */
final class ClassList {
    private static final String MAGIC = "bons_and_furious start_class_preload 1";
    private static final int MAX = 400_000;
    /** Mod file identity that never matches: the file could not be read. */
    static final String UNKNOWN = "?";

    final String game;
    final String[] moduleNames, moduleIds;
    final String[] names;
    final int[] module;
    final int[][] parents;
    /** Known, but never loaded ahead: it failed once, or a parent of it is made while the game runs. */
    final boolean[] held;

    private ClassList(String game, String[] moduleNames, String[] moduleIds, String[] names, int[] module, int[][] parents, boolean[] held) {
        this.game = game;
        this.moduleNames = moduleNames;
        this.moduleIds = moduleIds;
        this.names = names;
        this.module = module;
        this.parents = parents;
        this.held = held;
    }

    int size() {
        return names.length;
    }

    /** Which entries still hold: same game, same mod file, and the same for every parent. */
    boolean[] usable(Map<String, String> now, String gameNow) {
        boolean[] file = new boolean[moduleNames.length];
        for (int i = 0; i < file.length; i++) file[i] = game.equals(gameNow) && !UNKNOWN.equals(moduleIds[i]) && moduleIds[i].equals(now.get(moduleNames[i]));
        byte[] known = new byte[names.length];
        boolean[] out = new boolean[names.length];
        for (int i = 0; i < out.length; i++) out[i] = holds(i, known, file, 0);
        return out;
    }

    private boolean holds(int i, byte[] known, boolean[] file, int depth) {
        if (known[i] != 0) return known[i] == 1;
        known[i] = 2;                                   // also ends a loop in a damaged file
        if (depth > 256 || !file[module[i]]) return false;
        for (int p : parents[i]) if (!holds(p, known, file, depth + 1)) return false;
        known[i] = 1;
        return true;
    }

    // ------------------------------------------------------------------------------------------------ file

    /** The list in the file, or null when there is none or it is damaged. */
    static ClassList read(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file), 1 << 16), StandardCharsets.UTF_8), 1 << 16)) {
            if (!MAGIC.equals(in.readLine())) return null;
            String game = in.readLine();
            int m = count(in.readLine(), "files ");
            String[] moduleNames = new String[m], moduleIds = new String[m];
            for (int i = 0; i < m; i++) {
                String l = in.readLine();
                int t = l.indexOf('\t');
                moduleNames[i] = l.substring(0, t);
                moduleIds[i] = l.substring(t + 1);
            }
            int n = count(in.readLine(), "classes ");
            String[] names = new String[n];
            int[] module = new int[n];
            int[][] parents = new int[n][];
            boolean[] held = new boolean[n];
            int[] some = new int[64], none = new int[0];
            for (int i = 0; i < n; i++) {
                String l = in.readLine();
                int a = l.indexOf('\t'), b = l.indexOf('\t', a + 1), e = l.length(), k = 0;
                held[i] = l.charAt(0) == '-';
                names[i] = l.substring(1, a);
                module[i] = Integer.parseInt(l, a + 1, b, 10);
                if (module[i] < 0 || module[i] >= m) return null;
                for (int at = b + 1; at < e; ) {
                    int c = l.indexOf(',', at);
                    if (c < 0) c = e;
                    if (k == some.length) some = Arrays.copyOf(some, k * 2);
                    int p = Integer.parseInt(l, at, c, 10);
                    if (p < 0 || p >= n) return null;
                    some[k++] = p;
                    at = c + 1;
                }
                parents[i] = k == 0 ? none : Arrays.copyOf(some, k);
            }
            return "end".equals(in.readLine()) ? new ClassList(game, moduleNames, moduleIds, names, module, parents, held) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static int count(String line, String head) {
        if (line == null || !line.startsWith(head)) throw new IllegalArgumentException(line);
        int n = Integer.parseInt(line.substring(head.length()));
        if (n < 0 || n > MAX) throw new IllegalArgumentException(line);
        return n;
    }

    /** Writes the list to a temporary file in the same folder and moves it into place. */
    void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(tmp), 1 << 16), StandardCharsets.UTF_8), 1 << 16)) {
            out.write(MAGIC + "\n" + game + "\nfiles " + moduleNames.length + "\n");
            for (int i = 0; i < moduleNames.length; i++) out.write(moduleNames[i] + "\t" + moduleIds[i] + "\n");
            out.write("classes " + names.length + "\n");
            for (int i = 0; i < names.length; i++) {
                out.write(held[i] ? '-' : '+');
                out.write(names[i]);
                out.write('\t');
                out.write(Integer.toString(module[i]));
                out.write('\t');
                for (int k = 0; k < parents[i].length; k++) {
                    if (k > 0) out.write(',');
                    out.write(Integer.toString(parents[i][k]));
                }
                out.write('\n');
            }
            out.write("end\n");
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ------------------------------------------------------------------------------------------------ building

    /**
     * The list for the next start: the given names in order, each after its parents. Only classes that are loaded now and
     * come from the game's class loader get an entry.
     *
     * @param loaded  the loaded class of a name, or null
     * @param files   mod file identities by module name
     * @param moduleOf the module name of a class, null when it has none
     * @param hold    names never to load ahead
     * @param foreign whether a parent class of another loader comes from a file (some mods define such classes while running)
     */
    static ClassList build(String game, Iterable<String> order, ClassLoader loader, Function<String, Class<?>> loaded, Map<String, String> files,
                           Function<Class<?>, String> moduleOf, Set<String> hold, Predicate<Class<?>> foreign) {
        Building b = new Building(loader, files, moduleOf, hold, foreign);
        for (String name : order) {
            if (b.names.size() >= MAX - 1000) break;
            if (b.index.containsKey(name)) continue;
            Class<?> c = loaded.apply(name);
            if (c != null && c.getClassLoader() == loader && c.getName().equals(name)) b.add(c);
        }
        int n = b.names.size();
        int[] module = new int[n];
        boolean[] held = new boolean[n];
        for (int i = 0; i < n; i++) {
            module[i] = b.module.get(i);
            held[i] = b.held.get(i);
        }
        return new ClassList(game, b.moduleNames.keySet().toArray(new String[0]), b.moduleIds.toArray(new String[0]), b.names.toArray(new String[0]), module,
                b.parents.toArray(new int[0][]), held);
    }

    private static final class Building {
        final ClassLoader loader;
        final Map<String, String> files;
        final Function<Class<?>, String> moduleOf;
        final Set<String> hold;
        final Predicate<Class<?>> foreign;
        final Map<Class<?>, Boolean> foreignKnown = new HashMap<>();
        final Map<String, Integer> index = new HashMap<>();
        final Set<String> unwritable = new HashSet<>();
        final LinkedHashMap<String, Integer> moduleNames = new LinkedHashMap<>();
        final List<String> moduleIds = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final List<Integer> module = new ArrayList<>();
        final List<int[]> parents = new ArrayList<>();
        final List<Boolean> held = new ArrayList<>();

        Building(ClassLoader loader, Map<String, String> files, Function<Class<?>, String> moduleOf, Set<String> hold, Predicate<Class<?>> foreign) {
            this.loader = loader;
            this.files = files;
            this.moduleOf = moduleOf;
            this.hold = hold;
            this.foreign = foreign;
        }

        /** The entry of a loaded class, added after its parents; -1 when it cannot have one. */
        int add(Class<?> c) {
            String name = c.getName();
            Integer known = index.get(name);
            if (known != null) return known;
            if (unwritable.contains(name)) return -1;
            String from = moduleOf.apply(c);
            boolean hidden = c.isHidden() || c.isArray() || !plain(name) || from == null, hold = this.hold.contains(name);
            List<Class<?>> up = new ArrayList<>(Arrays.asList(c.getInterfaces()));
            if (c.getSuperclass() != null) up.add(0, c.getSuperclass());
            int[] ids = new int[up.size()];
            int k = 0;
            for (Class<?> p : up) {
                if (p.getClassLoader() == loader) {
                    int i = add(p);
                    if (i < 0) hidden = true;
                    else ids[k++] = i;
                } else if (!foreignKnown.computeIfAbsent(p, foreign::test)) {
                    hold = true;
                }
            }
            if (hidden) {
                unwritable.add(name);
                return -1;
            }
            int i = names.size();
            index.put(name, i);
            names.add(name);
            module.add(moduleNames.computeIfAbsent(from, m -> {
                moduleIds.add(files.getOrDefault(m, UNKNOWN));
                return moduleIds.size() - 1;
            }));
            parents.add(Arrays.copyOf(ids, k));
            held.add(hold);
            return i;
        }
    }

    private static boolean plain(String name) {
        for (int i = 0; i < name.length(); i++) if (name.charAt(i) <= ' ') return false;
        return !name.isEmpty() && name.indexOf('/') < 0;
    }
}
