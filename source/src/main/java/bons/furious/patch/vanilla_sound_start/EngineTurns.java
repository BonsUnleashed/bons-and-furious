package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_sound_engine_one_thread_at_a_time (Minecraft 1.21.1, client).
 *
 * <p>Minecraft's sound engine keeps the sounds it plays in ordinary lists and maps, made for one thread. A mod that starts a sound from
 * another thread than the game's own changes them while the game walks through them, and sooner or later the game stops with a
 * ConcurrentModificationException in SoundEngine.tickNonPaused. Seen on Minecraft 1.20.1 with Queen Bee 3.1.4 in single player: its bee
 * starts its flight sound in getAmbientSound, which the thread of the built-in server calls, too.
 *
 * <p>So every method of the engine that touches these lists takes its turn here: one thread at a time, first come, first served. Every call
 * stays on its own thread, in its own place, with its own answer or error, as if the threads had never met. A thread that has its turn
 * already (the engine ticks a sound, the sound asks the engine something) goes on at once. While only the game's own thread uses the
 * engine, nobody ever waits. The list of the subtitles on the screen is part of this: a start adds to it, inside the engine, and the game
 * walks through it to draw them. Mods that walk through the engine's map themselves (on 1.20.1 Ad Astra when a radio is switched, Ribbits
 * when a ribbit stops playing, FDLib's music system) are not covered.
 *
 * <p>Ported to 1.21.1: the engine keeps the same lists and is still made for one thread. The turn around FDLib's own method that the
 * Forge version has is left out.
 *
 * <p>Nobody waits for good. Two threads can need each other: a sound that asks the server's thread something while the engine ticks it, and
 * the server's thread that wants to start a sound. After two waits of 100 ms a thread goes ahead without its turn, as in Minecraft. From then
 * on nobody waits for that one turn any more: the engine calls its own methods, too, and each of them would wait anew. Whenever somebody has
 * waited in vain, the next waits are half as long. The sound thread never waits here, because the thread that has the engine may be waiting
 * for it.
 *
 * <p>-Dbons_and_furious.soundEngine.turns=false: Minecraft's way.
 */
public final class EngineTurns {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.soundEngine.turns", "true"));
    /** Two waits, not one: a standstill of the whole game (garbage collection) or an interrupt uses up one of them only. Not many short ones: every new wait begins at the end of the queue. */
    private static int rounds = 2;
    private static final int ROUND_MS = 100;
    /** What SoundEngineExecutor calls its thread. */
    private static final String SOUND_THREAD = "Sound engine";
    /** How many different sounds are named in the log. */
    private static final int NAMED = 10;
    private static final Set<ResourceLocation> TOLD = new HashSet<>();
    private static volatile boolean gaveUp;
    private static final LongAdder OTHERS = new LongAdder(), WAITED = new LongAdder(), GAME_WAITED = new LongAdder(), WAITED_NS = new LongAdder(), WITHOUT = new LongAdder();
    private static final LongAccumulator LONGEST_NS = new LongAccumulator(Long::max, 0L);
    /** Is this the game's own thread? The test programs put their own answer in. */
    public static volatile BooleanSupplier gameThread = RenderSystem::isOnRenderThread;

    static {
        if (EarlyHandleFuture.METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_sound_engine_one_thread_at_a_time: " + summary()),
                    "Bons and Furious sound engine turns summary"));
        }
    }

    /** Fair, and enter does not jump the queue: a thread that starts one sound after the other cannot keep the game's own thread out. */
    private final ReentrantLock lock = new ReentrantLock(true);
    /** How many turns are over; and the one that somebody has waited for in vain, so that nobody waits for it again. */
    private volatile long over, hopeless = -1L;
    /** How often in a row somebody has waited in vain: each time halves the next waits. */
    private volatile int vain;

    public static String summary() {
        return "starts from other threads " + OTHERS.sum() + "; calls that waited for their turn " + WAITED.sum() + " (" + GAME_WAITED.sum() + " of them on the game's own thread), "
                + WAITED_NS.sum() / 1000L + " us in all, longest " + LONGEST_NS.get() / 1000L + " us; went ahead without a turn " + WITHOUT.sum();
    }

    /** Before a method of the engine. True: the engine is this thread's until leave. False: it goes ahead as in Minecraft. */
    public boolean enter() {
        return ACTIVE && ((!this.lock.hasQueuedThreads() || this.lock.isHeldByCurrentThread()) && this.lock.tryLock() || this.waitForIt());
    }

    /** The same before the three methods that start a sound. */
    public boolean enter(SoundInstance sound) {
        if (ACTIVE && !gameThread.getAsBoolean()) startFromElsewhere(sound);
        return this.enter();
    }

    /** After the method, also when it failed; turn: what enter said. */
    public void leave(boolean turn) {
        if (!turn) return;
        if (this.lock.getHoldCount() == 1) this.over++;   // written only by the thread that has the engine
        this.lock.unlock();
    }

    private boolean waitForIt() {
        boolean turn = Thread.currentThread().getName().equals(SOUND_THREAD) ? this.lock.tryLock() : this.hopeless != this.over && this.waitFor();
        if (!turn && EarlyHandleFuture.METRICS) WITHOUT.increment();
        return turn;
    }

    private boolean waitFor() {
        long from = System.nanoTime(), lasts = -1L;
        boolean turn = false, interrupted = false;
        for (int i = rounds; i > 0 && !turn; i--) {
            long whose = this.over;
            try {
                turn = this.lock.tryLock(ROUND_MS >> this.vain, TimeUnit.MILLISECONDS);
                lasts = whose;                            // in vain: this turn has lasted the whole wait, or it is over
            } catch (InterruptedException e) {
                interrupted = true;                       // not meant for this wait: handed on below
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
        if (!turn) this.hopeless = lasts;
        this.vain = turn ? 0 : Math.min(4, this.vain + 1);
        long ns = System.nanoTime() - from;
        if (EarlyHandleFuture.METRICS) {
            WAITED.increment();
            if (gameThread.getAsBoolean()) GAME_WAITED.increment();
            WAITED_NS.add(ns);
            LONGEST_NS.accumulate(ns);
        }
        if (!turn && !gaveUp) {
            gaveUp = true;
            LOGGER.info("Bons and Furious: vanilla_sound_engine_one_thread_at_a_time: the thread \"{}\" waited {} ms for the sound engine and goes ahead without its turn, as in "
                    + "Minecraft (said once).", Thread.currentThread().getName(), ns / 1_000_000L);
        }
        return turn;
    }

    /** Can no other thread get between the steps of the start this thread is making? vanilla_sound_start_no_wait needs that. */
    public static boolean alone(Object engine) {
        return ACTIVE && engine instanceof EngineTurnOwner o ? o.bons$turns().lock.isHeldByCurrentThread() : gameThread.getAsBoolean();
    }

    /** Names the sound and the code that starts it, once per sound: whoever wrote that code can mend it. */
    private static void startFromElsewhere(SoundInstance sound) {
        if (EarlyHandleFuture.METRICS) OTHERS.increment();
        ResourceLocation id;
        try {
            id = sound.getLocation();
        } catch (RuntimeException e) {
            return;                                       // no sound, or one without a name: the start itself deals with that
        }
        synchronized (TOLD) {
            if (TOLD.size() >= NAMED || !TOLD.add(id)) return;
        }
        String by = StackWalker.getInstance().walk(frames -> frames.filter(EngineTurns::someMod).findFirst()).map(f -> f.getClassName() + "." + f.getMethodName()).orElse("unknown code");
        LOGGER.info("Bons and Furious: vanilla_sound_engine_one_thread_at_a_time: {} started the sound {} from the thread \"{}\". Minecraft's sound engine is made for the game's "
                + "own thread only, so the threads take turns there.", by, id, Thread.currentThread().getName());
    }

    /** Neither the game nor NeoForge (its event bus included) nor ours. A mod's code inside one of the game's methods has a name like handler$abc000$mod$name. */
    private static boolean someMod(StackWalker.StackFrame f) {
        String c = f.getClassName(), m = f.getMethodName();
        if (c.startsWith("bons.furious.") || c.startsWith("net.minecraft.client.sounds.") || c.startsWith("java.") || m.contains("$bons")) return false;
        return !c.startsWith("net.minecraft.") && !c.startsWith("net.neoforged.") || m.matches("[a-zA-Z]+\\$[a-z]{3}\\d{3}\\$.*");
    }
}
