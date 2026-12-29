package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.HandleSlot;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_sound_start_no_wait (Minecraft 1.21.1, client): a handle whose channel comes later (EarlyHandleFuture). */
@Mixin(value = ChannelAccess.ChannelHandle.class, remap = false)
public abstract class ChannelHandleMixin implements HandleSlot {
    @Shadow
    Channel channel;

    @Shadow
    private boolean stopped;

    @Override
    public void bons$channel(Channel channel) {
        this.channel = channel;
    }

    @Override
    public void bons$noChannel() {
        this.stopped = true;
    }
}