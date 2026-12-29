package bons.furious.patch.flywheel_workers;

import org.apache.logging.log4j.LogManager;

/**
 * Bons and Furious switch flywheel_worker_priority (Flywheel 1.0.6, Jar-in-Jar in Create 6.0.10; client; since 1.1.4). Idea: ours.
 *
 * What Flywheel does. ParallelTaskExecutor.startWorkers starts up to ten helper threads at Java priority 3 (Windows: below
 * normal). Each frame hands them a few dozen tiny tasks (about 6 us each), and the render thread, which Minecraft runs at
 * priority 10, waits in syncUntil until the last of them is done. When every processor is busy (chunk meshes, level of
 * detail, world generation, the JIT compiler), Windows takes the processor away from a below-normal thread first, also in the
 * middle of such a task; the render thread then waits 5-30 ms for work of a few microseconds.
 *
 * What the switch does. The helpers start at priority {@link #PRIORITY} (7, Windows: above normal). They run the same tasks,
 * taken from the same queue; which helper runs which task was never fixed. Never lower than Flywheel's own value. On systems
 * where Java ignores thread priorities (Linux by default) nothing changes.
 *
 * Ported to 1.21.1: startWorkers of Flywheel 1.0.6 sets the same priority 3 in the same way.
 *
 * -Dbons_and_furious.flywheelWorkerPriority=N asks for another priority (1-10; 3 = as shipped).
 */
public final class WorkerPriority {
    public static final int PRIORITY = Math.max(Thread.MIN_PRIORITY, Math.min(Thread.MAX_PRIORITY, Integer.getInteger("bons_and_furious.flywheelWorkerPriority", 7)));
    private static boolean announced;

    private WorkerPriority() {}

    /** The priority of a helper thread Flywheel is about to start at `stock` (startWorkers, one thread at a time). */
    public static int of(int stock) {
        if (PRIORITY <= stock) return stock;
        if (!announced) {
            announced = true;
            LogManager.getLogger("Bons and Furious").info("Bons and Furious: flywheel_worker_priority applies (Flywheel's helper threads run at priority {} instead of {})", PRIORITY, stock);
        }
        return PRIORITY;
    }
}
