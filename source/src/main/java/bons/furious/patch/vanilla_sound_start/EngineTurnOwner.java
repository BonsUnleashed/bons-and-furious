package bons.furious.patch.vanilla_sound_start;

/** Added to SoundEngine, and to the SoundManager around it, by vanilla_sound_engine_one_thread_at_a_time: whose turn it is. */
public interface EngineTurnOwner {
    EngineTurns bons$turns();
}
