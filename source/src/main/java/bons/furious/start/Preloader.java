package bons.furious.start;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

/**
 * start_class_preload, part 4 of 5: a few threads of lower priority load the listed classes ahead of the game, front to back, with
 * Class.forName(name, false, gameLoader): read, transformed and defined as always, but not initialised and not linked.
 *
 * A class is only started when nothing in its ancestry still needs Mixin or a coremod. Such a parent is loaded by the game;
 * the classes built on it wait in a list until the class loader has it. So a preload thread never holds the lock of one class
 * while it waits for a class that itself waits for Mixin.
 *
 * The threads stay, asleep, until the start is over. LWJGL 3.3.1 (Minecraft 1.20.1) takes the game down when any thread ends in the
 * moment between the loading of lwjgl.dll and its first call, and a finished list could fall into that moment.
 */
final class Preloader {
    /** Loads one class without initialising it. */
    interface Loading {
        void load(String name) throws Throwable;
    }

    /** The gate knows preload threads by this type. */
    final class Worker extends Thread {
        Worker(int number) {
            super("Bons and Furious class preload " + number);
            setDaemon(true);
            setPriority(NORM_PRIORITY - 1);
        }

        @Override
        public void run() {
            try {
                work();
            } catch (Throwable t) {
                stop = true;
                trouble = t;
            } finally {
                alive.decrementAndGet();
            }
        }
    }

    final AtomicInteger alive = new AtomicInteger();
    final LongAdder done = new LongAdder(), late = new LongAdder(), waited = new LongAdder();
    final Set<String> failed = ConcurrentHashMap.newKeySet(), skipped = ConcurrentHashMap.newKeySet();
    volatile Throwable trouble;
    volatile boolean stop;

    private static final long POLL_NANOS = 1_000_000L;
    private final ClassList list;
    private final boolean[] usable;
    private final Predicate<String> own;             // a preload thread may load it by itself
    private final Predicate<String> isLoaded;
    private final Loading loading;
    /** Nothing in the ancestry of this entry, itself included, is left for the game. Only ever goes from false to true. */
    private final boolean[] clear;
    private final AtomicInteger next = new AtomicInteger();
    private final Queue<Integer> ready = new ConcurrentLinkedQueue<>();
    private final ReentrantLock waitingLock = new ReentrantLock();
    private final Map<Integer, List<Integer>> waiting = new HashMap<>();      // guarded by waitingLock: parent the game must load -> entries
    private volatile int waitingFor;
    private volatile long lastPoll;

    Preloader(ClassList list, boolean[] usable, Predicate<String> own, Predicate<String> isLoaded, Loading loading) {
        this.list = list;
        this.usable = usable;
        this.own = own;
        this.isLoaded = isLoaded;
        this.loading = loading;
        this.clear = new boolean[list.size()];
    }

    void start(int threads, ClassLoader context) {
        alive.set(threads);
        for (int i = 1; i <= threads; i++) {
            Worker w = new Worker(i);
            w.setContextClassLoader(context);
            w.start();
        }
    }

    private void work() throws InterruptedException {
        while (!stop) {
            if (waitingFor > 0 && System.nanoTime() - lastPoll > POLL_NANOS) poll();
            Integer r = ready.poll();
            if (r != null) {
                entry(r);
                continue;
            }
            int i = next.get() < list.size() ? next.getAndIncrement() : list.size();
            if (i < list.size()) entry(i);
            else Thread.sleep(waitingFor > 0 || !ready.isEmpty() ? 2 : 20);
        }
    }

    /** Loads the entry, or files it under the parent the game has to load first. */
    private void entry(int i) {
        String name = list.names[i];
        if (!usable[i] || list.held[i] || !own.test(name)) return;
        if (isLoaded.test(name)) {
            late.increment();
            return;
        }
        int parent = missing(i, 0);
        if (parent >= 0) {
            waitingLock.lock();
            try {
                waiting.computeIfAbsent(parent, k -> new ArrayList<>()).add(i);
                waitingFor = waiting.size();
            } finally {
                waitingLock.unlock();
            }
            return;
        }
        try {
            loading.load(name);
            done.increment();
        } catch (MixinGate.Skip s) {
            skipped.add(name);
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable t) {
            failed.add(name);
        }
    }

    /** The first ancestor of the entry that the game has to load and has not loaded yet, or -1. */
    private int missing(int i, int depth) {
        if (depth > 256) return i;
        for (int p : list.parents[i]) {
            if (clear[p]) continue;
            String name = list.names[p];
            if (!isLoaded.test(name)) {              // a loaded class has all of its ancestors loaded
                if (list.held[p] || !own.test(name)) return p;
                int m = missing(p, depth + 1);
                if (m >= 0) return m;
            }
            clear[p] = true;
        }
        return -1;
    }

    /** Releases the entries whose parent the game has loaded by now. One thread at a time. */
    private void poll() {
        if (!waitingLock.tryLock()) return;
        try {
            for (var it = waiting.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, List<Integer>> e = it.next();
                if (!isLoaded.test(list.names[e.getKey()])) continue;
                it.remove();
                ready.addAll(e.getValue());
                waited.add(e.getValue().size());
            }
            waitingFor = waiting.size();
            lastPoll = System.nanoTime();
        } finally {
            waitingLock.unlock();
        }
    }

    /** Entries not reached or still waiting for a parent when the start was over. */
    int open() {
        waitingLock.lock();
        try {
            int n = ready.size() + Math.max(0, list.size() - next.get());
            for (List<Integer> l : waiting.values()) n += l.size();
            return n;
        } finally {
            waitingLock.unlock();
        }
    }
}
