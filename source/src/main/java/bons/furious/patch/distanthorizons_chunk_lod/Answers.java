package bons.furious.patch.distanthorizons_chunk_lod;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;

/**
 * Keeps the switches of this group honest (Distant Horizons 3.3.3; both sides). Each of them works out by a shorter way what Distant Horizons works
 * out itself, and the result is meant to be exactly the same. Three of them read chunks, whose classes other mods may change. So the first answers of
 * a run, and after that one in 512, are worked out both ways: Distant Horizons' own answer is used and ours is compared with it. The server may change
 * a chunk meanwhile. So when the two disagree, ours is worked out once more: if it is another one now, the chunk is changing and there is no verdict.
 * If it is the same, all of it is repeated, and only a difference that is there five times counts. Then it is logged and the switch is off for the
 * rest of the run.
 *
 * -Dbons_and_furious.(name)=false keeps a switch off from the start (the config switch acts when the classes are transformed).
 * -Dbons_and_furious.dhChunkLod.verify=true (test runs) works every answer out both ways, and .metrics=true prints the counts when the game ends.
 */
public final class Answers {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.dhChunkLod.verify"), METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.dhChunkLod.metrics");
    private static final int FIRST = 16, EVERY = 512, LOGGED = 20;
    /** How often a difference is looked at again before it counts. */
    static final int AGAIN = 4;

    public final String key;
    private volatile boolean on, wrong;
    private final AtomicLong asked = new AtomicLong();
    /** answers of ours that were used; worked out both ways; no verdict, because the original gave another answer the next time (a chunk that is changing); left to Distant Horizons; different */
    public final LongAdder used = new LongAdder(), compared = new LongAdder(), moved = new LongAdder(), left = new LongAdder(), different = new LongAdder();

    Answers(String key, String name, boolean ready) {
        this.key = key;
        this.on = ready && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious." + name, "true"));
        if (!ready) LOGGER.warn("Bons and Furious: {} stays off: a private field it reads is not where Distant Horizons 3.3.3 and Minecraft 1.21.1 have it", key);
        if (METRICS) Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println(this), "Bons and Furious " + key + " summary"));
    }

    public boolean on() {
        return this.on;
    }

    /** False once an answer of this one was found wrong: another switch that works with the same reading then leaves it alone as well. Switched off by config or flag says nothing about that. */
    boolean trusted() {
        return !this.wrong;
    }

    /** True when this answer is to be worked out both ways. */
    boolean both() {
        if (VERIFY) return true;
        long n = this.asked.getAndIncrement();
        return n < FIRST || n % EVERY == 0;
    }

    /** A difference that stayed: Distant Horizons' answer was used. In a verify run the switch goes on, so that every difference is counted. */
    void differs(String where) {
        this.different.increment();
        if (!VERIFY) {
            this.on = false;
            this.wrong = true;
        }
        if (this.different.sum() <= LOGGED) {
            LOGGER.error("Bons and Furious: {} came to another result than Distant Horizons ({}). Distant Horizons' own was used{}", this.key, where,
                    VERIFY ? "" : ", and the switch is off for the rest of this run");
        }
    }

    @Override
    public String toString() {
        return "Bons and Furious " + this.key + ": used " + this.used.sum() + ", worked out both ways " + this.compared.sum() + ", no verdict because the original changed meanwhile "
                + this.moved.sum() + ", left to Distant Horizons " + this.left.sum() + ", different " + this.different.sum();
    }
}
