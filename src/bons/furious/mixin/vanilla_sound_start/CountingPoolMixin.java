package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.PoolCount;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_sound_start_no_wait (Minecraft 1.20.1, client): Library$CountingChannelPool, its limit (m_6492_) minus its channels in use (m_6500_). */
@Mixin(targets = "com.mojang.blaze3d.audio.Library$CountingChannelPool", remap = false)
public abstract class CountingPoolMixin implements PoolCount {
    @Shadow
    public abstract int m_6492_();

    @Shadow
    public abstract int m_6500_();

    @Override
    public int bons$freeChannels() {
        return this.m_6492_() - this.m_6500_();
    }
}