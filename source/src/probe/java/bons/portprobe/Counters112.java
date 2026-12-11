package bons.portprobe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Development-only (never shipped), 1.1.2+mc1.21.1 port: what the helpers of the three switches this port adds counted, read when
 * the probe writes its result (Counters110's way: every static LongAdder, AtomicLong, AtomicInteger, boolean, int and long field of
 * each helper, by reflection). VeinGrid (immersiveengineering_vein_overlap_grid) and AddScratch (vanilla_density_add_scratch) on both
 * sides, TextureRegistryReads (distanthorizons_texture_registry_reads) on the client. Also BiomeFirst$Columns.stopHooked (bug sweep 6
 * F71: the column pairs listen for the server's stop once a thread has made its pair). A helper whose class cannot be loaded is
 * reported as unavailable; reading a helper initializes it, so a helper that never ran has every counter at 0.
 */
final class Counters112 {
    private Counters112() {
    }

    /** {side, helper class}: "client" helpers are read by the client probe only. */
    private static final String[][] HELPERS = {
            {"both", "bons.furious.patch.immersiveengineering_veins.VeinGrid"},
            {"both", "bons.furious.patch.vanilla_zero_term.AddScratch"},
            {"both", "bons.furious.patch.formations_biome_first.BiomeFirst$Columns"},
            {"client", "bons.furious.patch.distanthorizons_texture_reads.TextureRegistryReads"},
    };

    static Map<String, Object> read(boolean client) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String[] h : HELPERS) {
            if (h[0].equals("client") && !client) continue;
            Map<String, Object> row = new TreeMap<>();
            try {
                Class<?> type = Class.forName(h[1], true, Counters112.class.getClassLoader());
                for (Field f : type.getDeclaredFields()) {
                    if (!Modifier.isStatic(f.getModifiers())) continue;
                    Class<?> t = f.getType();
                    if (!(t == LongAdder.class || t == AtomicLong.class || t == AtomicInteger.class || t == boolean.class || t == int.class
                            || t == long.class)) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(null);
                        if (v instanceof LongAdder a) row.put(f.getName(), a.sum());
                        else if (v instanceof AtomicLong a) row.put(f.getName(), a.get());
                        else if (v instanceof AtomicInteger a) row.put(f.getName(), a.get());
                        else row.put(f.getName(), v);
                    } catch (Throwable e) {
                        row.put(f.getName(), "unreadable: " + e);
                    }
                }
            } catch (Throwable e) {
                row.put("unavailable", e.toString());
            }
            out.put(h[1].substring(h[1].lastIndexOf('.') + 1), row);
        }
        System.out.println("BONS_PORT_COUNTERS112 " + out);
        return out;
    }
}
