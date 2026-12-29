package bons.furious.patch.forge_state_ids;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;

/**
 * Bons and Furious switch forge_snapshot_same_state_ids (NeoForge 21.1 on Minecraft 1.21.1): the bracket around NeoForge's bake of the
 * block registry, during which the block state number table may take its set-aside content back (StateIdMapMixin).
 *
 * <p>Ported to 1.21.1: nothing differs here. The first bake of a game start finds an empty table and fills it as always.
 *
 * <p>-Dbons_and_furious.stateIds=false keeps NeoForge's clear and refill (the config switch acts at class transformation);
 * .metrics=true logs every table that was kept or rebuilt.
 */
public final class StateIdBake {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.stateIds", "true"));
    public static final boolean METRICS = Boolean.getBoolean("bons_and_furious.stateIds.metrics");
    /** Tables that took their old content back unchanged, tables rebuilt because something differed, states in the kept tables. */
    public static final AtomicLong KEPT = new AtomicLong(), REBUILT = new AtomicLong(), STATES = new AtomicLong();

    /** The table that took its old content back in the running bake. */
    public interface Table {
        /** The bake is over: a table whose refill stopped short of its old content is cut to what was refilled. */
        void bons$endOfBake();
    }

    private static volatile Thread baker;
    private static Table open;

    private StateIdBake() {
    }

    public static boolean begin() {
        if (!enabled || baker != null) return false;
        baker = Thread.currentThread();
        return true;
    }

    public static boolean running() {
        return baker == Thread.currentThread();
    }

    public static void opened(Table table) {
        open = table;
    }

    public static void end() {
        Table table = open;
        open = null;
        baker = null;
        if (table != null) table.bons$endOfBake();
    }

    public static void kept(int states) {
        KEPT.incrementAndGet();
        STATES.addAndGet(states);
        if (METRICS) LOGGER.info("Bons and Furious forge_snapshot_same_state_ids: {} block state numbers kept", states);
    }

    public static void rebuilt(int same) {
        REBUILT.incrementAndGet();
        if (METRICS) LOGGER.info("Bons and Furious forge_snapshot_same_state_ids: the block state numbers changed after the first {}, table rebuilt", same);
    }
}
