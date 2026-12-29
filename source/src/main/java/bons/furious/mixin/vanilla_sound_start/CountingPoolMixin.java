package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.PoolCount;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_sound_start_no_wait (Minecraft 1.21.1, client): Library$CountingChannelPool, its limit minus its channels in use. */
@Mixin(targets = "com.mojang.blaze3d.audio.Library$CountingChannelPool", remap = false)
public abstract class CountingPoolMixin implements PoolCount {
    @Shadow
    public abstract int getMaxCount();

    @Shadow
    public abstract int getUsedCount();

    @Override
    public int bons$freeChannels() {
        return this.getMaxCount() - this.getUsedCount();
    }
}