package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Library;
import java.util.concurrent.Executor;

/** Added to ChannelAccess: the free channels of its Library's pool right now (sound thread only), and the sound thread's queue. */
public interface SoundRoomOwner {
    int bons$freeNow(Library.Pool pool);

    Executor bons$queue();
}