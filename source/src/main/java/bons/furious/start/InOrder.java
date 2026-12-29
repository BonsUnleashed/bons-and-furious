package bons.furious.start;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.LongAdder;

/**
 * start_class_preload, part 5 of 5: the setup steps of the mods run one after another, in the order NeoForge hands them out.
 *
 * NeoForge hands the steps of all mods (construction, common setup, client setup and so on) to several threads at once. Many mods write
 * to shared tables there that are made for one thread. Such pairs rarely met before: nearly every step loads classes, and Mixin's
 * lock lets only one thread at a time do that. With the classes loaded ahead the steps really overlap: with the Forge version one of
 * about 25 client starts ended in "Failed to complete lifecycle event COMMON_SETUP", because two mods wrote to one registry of a
 * library together (none of 1,631 starts before had it). One after another is one of the orders NeoForge allows; it is what
 * "maxThreads = 1" in fml.toml does on a server. On a client that setting does not reach these steps: they run on the
 * threads of the resource reload.
 *
 * NeoForge hands over the step of a mod once the steps of the mods it depends on are done (ModLoader.dispatchParallelTask), so the
 * queue keeps that order. Nothing in NeoForge's own steps waits for another step (each is a CompletableFuture stage; the thread that
 * waits for all of them is not one of the queue's), so a single file cannot block itself.
 *
 * Ported to 1.21.1: only the names of the loader classes and that order of dependencies are new.
 *
 * Construction, and every step on a server, runs on NeoForge's own pool. There "maxThreads = 1" is the known way ({@link #one}): a pool of one thread
 * that lets another step run while one waits for something. On the Forge version a strict
 * queue cost 8 of the 17 seconds the switch saves on the client.
 */
final class InOrder implements Executor {
    static final LongAdder STEPS = new LongAdder();
    private final Executor on;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();      // guarded by itself, as is running
    private boolean running;

    /** NeoForge's own pool when it has one thread, otherwise a pool like it with one thread. An executor that is no pool gets the queue. */
    static Executor one(Executor pool) {
        if (!(pool instanceof ForkJoinPool p)) return new InOrder(pool);
        if (p.getParallelism() == 1) return p;
        return new ForkJoinPool(1, p.getFactory(), p.getUncaughtExceptionHandler(), p.getAsyncMode());
    }

    InOrder(Executor on) {
        this.on = on;
    }

    @Override
    public void execute(Runnable step) {
        if (step == null) throw new NullPointerException();
        synchronized (waiting) {
            waiting.add(step);
            if (running) return;
            running = true;
        }
        hand(step);
    }

    /** Asks for one thread of NeoForge's executor; it stays with this queue until the queue is empty. A refused step is not kept. */
    private void hand(Runnable step) {
        try {
            on.execute(this::drain);
        } catch (RuntimeException | Error e) {
            synchronized (waiting) {
                waiting.remove(step);
                running = false;
            }
            throw e;
        }
    }

    private void drain() {
        while (true) {
            Runnable step;
            synchronized (waiting) {
                step = waiting.poll();
                if (step == null) {
                    running = false;
                    return;
                }
            }
            STEPS.increment();
            boolean ended = false;
            try {
                step.run();
                ended = true;
            } finally {
                if (!ended) hand(null);       // the step threw: its thread ends as it would without the queue, the others go on
            }
        }
    }
}
