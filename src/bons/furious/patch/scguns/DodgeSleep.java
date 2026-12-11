package bons.furious.patch.scguns;

import java.util.concurrent.atomic.AtomicLong;

/**
 * scguns_adjudicator_dodge_no_sleep: what stands in for the Thread.sleep(400) of Scorched Guns' Adjudicator dodge task (our
 * own logic). Thread.sleep's contract without the wait: a negative time throws IllegalArgumentException, a pending interrupt
 * throws InterruptedException and clears the interrupt status, otherwise it returns at once.
 *
 * Rig-only flag: -Dbons_and_furious.dodgeSleep.metrics=true counts the waits left out and prints them at JVM exit
 * ("Bons and Furious scguns_adjudicator_dodge_no_sleep: ...").
 */
public final class DodgeSleep {
    static final boolean METRICS = Boolean.getBoolean("bons_and_furious.dodgeSleep.metrics");
    static final AtomicLong SKIPPED = new AtomicLong();
    static final AtomicLong SKIPPED_MS = new AtomicLong();

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println(
                    "Bons and Furious scguns_adjudicator_dodge_no_sleep: waits left out " + SKIPPED.get() + ", server time not slept "
                            + SKIPPED_MS.get() + " ms"), "Bons and Furious dodge metrics"));
        }
    }

    private DodgeSleep() {
    }

    public static void skip(long millis) throws InterruptedException {
        if (millis < 0) {
            throw new IllegalArgumentException("timeout value is negative");
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        if (METRICS) {
            SKIPPED.incrementAndGet();
            SKIPPED_MS.addAndGet(millis);
        }
    }
}
