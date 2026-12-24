package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.HandleSlot;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_sound_start_no_wait (Minecraft 1.20.1, client): a handle whose channel comes later (EarlyHandleFuture). */
@Mixin(value = ChannelAccess.ChannelHandle.class, remap = false)
public abstract class ChannelHandleMixin implements HandleSlot {
    @Shadow
    Channel f_120146_;

    @Shadow
    private boolean f_120147_;

    @Override
    public void bons$channel(Channel channel) {
        this.f_120146_ = channel;
    }

    @Override
    public void bons$noChannel() {
        this.f_120147_ = true;
    }
}