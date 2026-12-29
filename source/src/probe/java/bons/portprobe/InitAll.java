package bons.portprobe;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import net.neoforged.fml.ModList;

/**
 * Development-only (never shipped), 1.1.6+mc1.21.1 port: starts every class of the mod that is not a mixin, when the probe writes its result.
 * A helper whose static part throws (the same name twice in a Set.of stopped every client of candidate c4) is found on any run, not only where
 * the game happens to use it. Classes that need a mod or a side that is not here are counted, not reported.
 */
final class InitAll {
    private InitAll() {
    }

    private static boolean missing(Throwable root) {
        return root instanceof ClassNotFoundException || root instanceof NoClassDefFoundError && !String.valueOf(root.getMessage()).startsWith("Could not initialize")
                || String.valueOf(root.getMessage()).contains("invalid dist");
    }

    static Map<String, Object> run() {
        int started = 0, absent = 0;
        Map<String, Object> failures = new TreeMap<>();
        ClassLoader loader = InitAll.class.getClassLoader();
        for (var data : ModList.get().getModFileById("bons_and_furious").getFile().getScanResult().getClasses()) {
            String name = data.clazz().getClassName();
            if (!name.startsWith("bons.") || name.contains(".mixin.") || name.contains(".mixins.")) continue;
            try {
                Class.forName(name, true, loader);
                started++;
            } catch (Throwable e) {
                Throwable root = e;
                boolean gone = missing(e);
                while (root.getCause() != null && root.getCause() != root) {
                    root = root.getCause();
                    gone |= missing(root);
                }
                if (gone) absent++;
                else failures.put(name, e + (root == e ? "" : "; " + root));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("started", started);
        out.put("absent", absent);
        out.put("failures", failures);
        System.out.println("BONS_PORT_CLASS_INIT " + out);
        return out;
    }
}
