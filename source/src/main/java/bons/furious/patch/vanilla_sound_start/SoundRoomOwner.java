package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Library;

/** Added to ChannelAccess: the free channels of its Library's pool right now (sound thread only). */
public interface SoundRoomOwner {
    int bons$freeNow(Library.Pool pool);
}