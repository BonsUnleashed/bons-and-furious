package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Library;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * How many more channels each of the two pools of one Library can surely hand out (vanilla_sound_start_no_wait, see
 * EarlyHandleFuture). The sound thread writes the free count after every channel it takes; a channel that is given back is not
 * reported, so the number can only be too small. Requests that were made but not answered yet are counted from the moment they are
 * made. A ChannelAccess starts a new one whenever its sounds are cleared: requests that were dropped with the queue then count
 * nowhere, and nothing is certain until the first new request was answered.
 */
public final class SoundRoom {
    /** Channels kept back: sources other code may take from the same device. */
    static final int MARGIN = 2;
    /** Never run further ahead of the sound thread than this many requests: past it the game waits, as Minecraft always does. */
    static final int MAX_AHEAD = 32;

    private volatile int freeStatic, freeStreaming;
    private final AtomicInteger waitingStatic = new AtomicInteger(), waitingStreaming = new AtomicInteger();

    private AtomicInteger waiting(Library.Pool pool) {
        return pool == Library.Pool.STREAMING ? this.waitingStreaming : this.waitingStatic;
    }

    void asked(Library.Pool pool) {
        waiting(pool).incrementAndGet();
    }

    /** Sound thread, after the pool answered: first the free count, then the request is no longer waiting. */
    void answered(Library.Pool pool, int free) {
        if (pool == Library.Pool.STREAMING) this.freeStreaming = free;
        else this.freeStatic = free;
        waiting(pool).decrementAndGet();
    }

    /** True when the request just made (it is among the waiting ones) will surely get a channel. */
    boolean certain(Library.Pool pool) {
        int waiting = waiting(pool).get();                 // before the free count: see answered()
        int free = pool == Library.Pool.STREAMING ? this.freeStreaming : this.freeStatic;
        return waiting <= MAX_AHEAD && free - waiting >= MARGIN;
    }
}