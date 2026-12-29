package bons.furious.patch.vanilla_sound_start;

/** Added to Library$CountingChannelPool: its limit minus its channels in use. */
public interface PoolCount {
    int bons$freeChannels();
}