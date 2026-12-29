package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EngineTurnOwner;
import bons.furious.patch.vanilla_sound_start.EngineTurns;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_sound_engine_one_thread_at_a_time (Minecraft 1.21.1, client): where the subtitle display finds the turns of the game's sound engine. */
@Mixin(value = SoundManager.class, remap = false)
public abstract class SoundManagerTurnsMixin implements EngineTurnOwner {
    @Shadow
    @Final
    private SoundEngine soundEngine;

    @Override
    public EngineTurns bons$turns() {
        return ((EngineTurnOwner) this.soundEngine).bons$turns();
    }
}
