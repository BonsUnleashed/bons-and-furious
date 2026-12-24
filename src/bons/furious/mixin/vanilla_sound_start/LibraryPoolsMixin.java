package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.PoolCount;
import bons.furious.patch.vanilla_sound_start.PoolFree;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * vanilla_sound_start_no_wait (Minecraft 1.20.1, client): Library.acquireChannel (m_83697_) takes the channel as it did; how many the
 * asked pool has left afterwards is noted for the request that is being answered. Sound thread only. A pool that is not Minecraft's
 * counting pool reports -1, so nothing is ever certain with it.
 */
@Mixin(value = Library.class, remap = false)
public abstract class LibraryPoolsMixin implements PoolFree {
    @Unique
    private int bons$leftStatic, bons$leftStreaming;

    @WrapOperation(method = "m_83697_", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/audio/Library$ChannelPool;m_5574_()Lcom/mojang/blaze3d/audio/Channel;"))
    private Channel bons$noteLeft(@Coerce Object channels, Operation<Channel> original, @Local(argsOnly = true) Library.Pool pool) {
        Channel channel = original.call(channels);
        int left = channels instanceof PoolCount count ? count.bons$freeChannels() : -1;
        if (pool == Library.Pool.STREAMING) this.bons$leftStreaming = left;
        else this.bons$leftStatic = left;
        return channel;
    }

    @Override
    public int bons$free(Library.Pool pool) {
        return pool == Library.Pool.STREAMING ? this.bons$leftStreaming : this.bons$leftStatic;
    }
}