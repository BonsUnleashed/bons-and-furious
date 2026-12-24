package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.client.sounds.ChannelAccess;

/**
 * Bons and Furious switch vanilla_sound_start_no_wait (Minecraft 1.20.1, client). SRG member names.
 *
 * <p>SoundEngine.play asks the sound thread for a channel (ChannelAccess.createHandle) and waits for the answer. The request goes to
 * the end of that thread's queue, so the game waits until everything before it is done: the updates of other sounds and, with Sound
 * Physics Remastered, the ray casts of every sound that started just before. The answer itself is a small object (ChannelHandle) that
 * holds the channel; the game thread never looks into it. All it does with a handle is to post work for the sound thread, which runs
 * after the request because the queue keeps its order, and to ask later whether the sound has stopped.
 *
 * <p>So when a channel is certain to be free, play gets the handle at once, still empty, and the sound thread puts the channel in when it
 * reaches the request, before any work posted with that handle. The request, its place in the queue, the channel taken, the handle that
 * is put in ChannelAccess' set and the order of everything on the sound thread are Minecraft's. When it is not certain (the first
 * sounds after a start, a nearly full pool, the game more than 32 requests ahead) play waits as before.
 *
 * <p>The one difference: when OpenAL fails to create a source although the pool has room, Minecraft forgets the sound at once; here it
 * is known as a sound that has stopped until the next clean-up (one second). Neither is heard.
 *
 * <p>The wait had a side effect other mods can lean on: one sound's work was done before the next sound started. See SoundNeighbours for
 * the mods that were read for it, SoundNames for Sound Physics Remastered, which needs it.
 *
 * <p>-Dbons_and_furious.soundStart=false keeps the original wait; .metrics=true counts and times the waits (with soundStart=false: what
 * the original waits cost).
 */
public final class EarlyHandleFuture extends CompletableFuture<ChannelAccess.ChannelHandle> {
    public static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.soundStart", "true"));
    public static final boolean METRICS = Boolean.getBoolean("bons_and_furious.soundStart.metrics");
    private static final LongAdder EARLY = new LongAdder(), READY = new LongAdder(), WAITED = new LongAdder(), LOST = new LongAdder(), LATE = new LongAdder();
    /** Waits: total ns, longest ns, and how many took at least 0.1, 1, 5, 10 and 50 ms. */
    private static final AtomicLongArray WAIT = new AtomicLongArray(7);
    private static final long[] STEPS = {100_000L, 1_000_000L, 5_000_000L, 10_000_000L, 50_000_000L};

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_sound_start_no_wait: " + summary()),
                    "Bons and Furious sound start summary"));
        }
    }

    private final ChannelAccess access;
    private final Library.Pool pool;
    private final SoundRoom room;
    /** The handle of this request: made by whichever of the two threads comes first. */
    private final AtomicReference<ChannelAccess.ChannelHandle> handle = new AtomicReference<>();
    private final long made = METRICS ? System.nanoTime() : 0L;
    /** Rigs only: which start this request belongs to (SoundNameCheck). Set before play can post any work for the sound. */
    volatile SoundNameCheck.Start start;

    public EarlyHandleFuture(ChannelAccess access, Library.Pool pool, SoundRoom room) {
        this.access = access;
        this.pool = pool;
        this.room = room;
        room.asked(pool);
    }

    public static String summary() {
        return "sounds that did not wait " + EARLY.sum() + ", answer already there " + READY.sum() + ", waited " + WAITED.sum() + " (total "
                + WAIT.get(0) / 1000L + " us, longest " + WAIT.get(1) / 1000L + " us; at least 0.1 ms " + WAIT.get(2) + ", 1 ms " + WAIT.get(3)
                + ", 5 ms " + WAIT.get(4) + ", 10 ms " + WAIT.get(5) + ", 50 ms " + WAIT.get(6) + "); early handles that got no channel " + LOST.sum()
                + "; answers more than 1 ms after the request " + LATE.sum();
    }

    /** SoundEngine.play, in place of join(); clear: the other mods involved allow it for this start (SoundNeighbours). */
    public ChannelAccess.ChannelHandle handleNow(boolean clear) {
        if (METRICS) this.start = SoundNameCheck.taken();
        if (this.isDone()) {
            if (METRICS) READY.increment();
            return this.join();
        }
        if (ACTIVE && clear && SoundNames.STATE != SoundNames.UNKNOWN && this.room.certain(this.pool)) {
            ChannelAccess.ChannelHandle early = this.access.new ChannelHandle(null);
            if (this.handle.compareAndSet(null, early)) {
                if (METRICS) EARLY.increment();
                SoundNames.begin(((SoundRoomOwner) this.access).bons$queue());
                return early;
            }
        }
        if (!METRICS) return this.join();
        long t = System.nanoTime();
        ChannelAccess.ChannelHandle h = this.join();
        t = System.nanoTime() - t;
        WAITED.increment();
        WAIT.addAndGet(0, t);
        long longest;
        while (t > (longest = WAIT.get(1)) && !WAIT.compareAndSet(1, longest, t)) {
        }
        for (int i = 0; i < STEPS.length; i++) if (t >= STEPS[i]) WAIT.incrementAndGet(2 + i);
        return h;
    }

    /** Sound thread, where createHandle makes the handle: the one play already has, now with its channel, or the new one. */
    public ChannelAccess.ChannelHandle adopt(ChannelAccess.ChannelHandle made, Channel channel) {
        if (METRICS) SoundNameCheck.took(channel, this);
        if (this.handle.compareAndSet(null, made)) return made;
        ChannelAccess.ChannelHandle early = this.handle.get();
        ((HandleSlot) (Object) early).bons$channel(channel);
        return early;
    }

    /** Sound thread, the last step of a request, with its handle or with null when there was no channel. */
    @Override
    public boolean complete(ChannelAccess.ChannelHandle value) {
        if (METRICS && System.nanoTime() - this.made > 1_000_000L) LATE.increment();
        if (value == null) {
            // the slot is closed first: play cannot take an early handle any more and gets the null, as in Minecraft
            if (!this.handle.compareAndSet(null, this.access.new ChannelHandle(null))) {
                ((HandleSlot) (Object) this.handle.get()).bons$noChannel();
                if (METRICS) LOST.increment();
            }
        }
        this.room.answered(this.pool, ((SoundRoomOwner) this.access).bons$freeNow(this.pool));
        return super.complete(value);
    }
}