package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Library;

/** Added to Library: the free channels of a pool, read on the sound thread; -1 when the pool is not Minecraft's own counting pool. */
public interface PoolFree {
    int bons$free(Library.Pool pool);
}