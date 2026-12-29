package bons.furious.patch.geckolib_molang_table;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;

/**
 * Bons and Furious switch geckolib_molang_table_race (GeckoLib 4.8.4, client).
 *
 * GeckoLib reads every animation file as a task of its own on the background threads. All of them look up the variables of
 * animation formulas (query.anim_time and so on) in one static table, a plain Object2ObjectOpenHashMap, and add the names they
 * see first. When one thread enlarges that table while another adds or looks up a name, the table breaks: the game start hangs
 * with the threads searching forever, animations are dropped ("Unable to parse animation"), or a formula keeps a variable that
 * nobody updates any more. Seen as a hang while a large pack's 1,031 animation files were read on six threads.
 *
 * With the switch the table is a ConcurrentHashMap. GeckoLib uses it through get-or-add, contains and put only, so with one
 * thread every answer is the same. Room for many more names than a pack has keeps look-ups free of locks.
 * Runtime flag -Dbons_and_furious.geckolibMolangTableRace=false. GeckoLib is MIT; none of its code is carried.
 */
public final class VariableTable {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.geckolibMolangTableRace", "true"));
    private static final Logger LOGGER = LogUtils.getLogger();

    private VariableTable() {}

    public static <K, V> Map<K, V> create(Map<K, V> plain) {
        ConcurrentHashMap<K, V> table = new ConcurrentHashMap<>(1024);
        table.putAll(plain);
        LOGGER.info("Bons and Furious: geckolib_molang_table_race makes the table of animation variables safe for several threads");
        return table;
    }
}