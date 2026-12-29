package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Channel;

/** Added to ChannelAccess$ChannelHandle: fill in the channel later, or end a handle that will never get one. */
public interface HandleSlot {
    void bons$channel(Channel channel);

    void bons$noChannel();
}