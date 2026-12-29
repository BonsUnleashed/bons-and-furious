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
 * Development-only (never shipped), 1.1.6+mc1.21.1 port: what the helpers of the switches this port adds counted, read when the probe
 * writes its result (Counters112's way). The helpers are listed in probe-counters116.txt ("client <class>" or "both <class>"), which
 * port116n.py writes from the sources: every new helper with a static counter or a VERIFY / METRICS / SHADOW flag. A helper whose class
 * cannot be loaded is reported as unavailable; reading a helper initializes it, so a helper that never ran has every counter at 0.
 */
final class Counters116 {
    private Counters116() {
    }

    private static java.util.List<String[]> helpers() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try (var in = Counters116.class.getResourceAsStream("/probe-counters116.txt")) {
            for (String line : new String(java.util.Objects.requireNonNull(in).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R"))
                if (!line.isBlank() && !line.startsWith("#")) out.add(line.trim().split(" "));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    static Map<String, Object> read(boolean client) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String[] h : helpers()) {
            if (h[0].equals("client") && !client) continue;
            Map<String, Object> row = new TreeMap<>();
            try {
                Class<?> type = Class.forName(h[1], true, Counters116.class.getClassLoader());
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
            out.put(h[1].substring("bons.furious.".length()), row);
        }
        System.out.println("BONS_PORT_COUNTERS116 " + out);
        return out;
    }
}
