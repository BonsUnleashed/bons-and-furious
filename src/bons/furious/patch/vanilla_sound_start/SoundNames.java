package bons.furious.patch.vanilla_sound_start;

import com.sonicether.soundphysics.SoundPhysics;
import java.util.concurrent.Executor;
import net.minecraft.sounds.SoundSource;

/**
 * vanilla_sound_start_no_wait and Sound Physics Remastered 1.4.8. That mod passes a sound's category and name from the game thread to
 * the sound thread in two static fields: its hook in SoundEngine.play writes them once the handle is there, its hook in Channel.play
 * reads them. They only belong to the right sound because the next start waits until the sound thread has done everything before
 * it. A start that does not wait would let the game thread overwrite them with a later sound's.
 *
 * <p>So after an early start that one write is put into the sound thread's queue instead: behind the request for this sound's channel,
 * in front of the work that sets the sound up and plays it. The sound thread then finds the same values as with Minecraft's wait. A
 * sound whose data is still being loaded is played later, whenever its data is there; which name it finds was a matter of timing before
 * and still is.
 *
 * <p>The class carries none of Sound Physics' code. With a Sound Physics build the guard does not know the whole switch is off; should
 * the hook be missing all the same, no start is early.
 */
public final class SoundNames {
    private static final String SOUND_PHYSICS = "com.sonicether.soundphysics.SoundPhysics";
    static final int ABSENT = 0, ORDERED = 1, UNKNOWN = 2;
    static final int STATE = look(SOUND_PHYSICS);
    /** The sound thread's queue, from an early start until Sound Physics names that sound (a moment later, on the same thread). */
    private static final ThreadLocal<Executor> STARTING = new ThreadLocal<>();
    /** Rigs only: false leaves the write on the game thread, the mistake this class prevents. */
    public static volatile boolean inOrder = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.soundStart.names", "true"));

    private SoundNames() {
    }

    static int look(String name) {
        try {
            return OrderedNames.class.isAssignableFrom(Class.forName(name, false, SoundNames.class.getClassLoader())) ? ORDERED : UNKNOWN;
        } catch (ClassNotFoundException e) {
            return ABSENT;
        } catch (Throwable t) {
            return UNKNOWN;
        }
    }

    /** An early start on this thread: the name Sound Physics is about to write belongs into this queue. */
    static void begin(Executor queue) {
        if (STATE == ORDERED && inOrder) STARTING.set(queue);
    }

    /** SoundPhysics.setLastSoundCategoryAndName: true when the write was queued; the sound thread then makes the same call. */
    public static boolean later(SoundSource category, String name) {
        Executor queue = STARTING.get();
        if (EarlyHandleFuture.METRICS) SoundNameCheck.wrote(category, name, queue != null);
        if (queue == null) return false;
        STARTING.set(null);
        queue.execute(() -> SoundPhysics.setLastSoundCategoryAndName(category, name));
        return true;
    }
}
