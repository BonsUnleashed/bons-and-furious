package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EngineTurnOwner;
import bons.furious.patch.vanilla_sound_start.EngineTurns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * vanilla_sound_engine_one_thread_at_a_time (Minecraft 1.20.1 + Forge SoundEngine, client): the 14 public methods that touch the engine's lists, each wrapped
 * whole and otherwise untouched, take turns (EngineTurns). The other public methods (pause, resume, the listener's position, two texts for the debug screen and
 * the options) use none of the lists. Carries none of Minecraft's code.
 */
@Mixin(value = SoundEngine.class, remap = false)
public abstract class SoundEngineTurnsMixin implements EngineTurnOwner {
    @Unique
    private final EngineTurns bons$turns = new EngineTurns();

    @Override
    public EngineTurns bons$turns() {
        return this.bons$turns;
    }

    /** play */
    @WrapMethod(method = "m_120312_(Lnet/minecraft/client/resources/sounds/SoundInstance;)V")
    private void bons$play(SoundInstance sound, Operation<Void> original) {
        boolean turn = this.bons$turns.enter(sound);
        try {
            original.call(sound);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** playDelayed */
    @WrapMethod(method = "m_120276_(Lnet/minecraft/client/resources/sounds/SoundInstance;I)V")
    private void bons$playDelayed(SoundInstance sound, int delay, Operation<Void> original) {
        boolean turn = this.bons$turns.enter(sound);
        try {
            original.call(sound, delay);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** queueTickingSound */
    @WrapMethod(method = "m_120282_(Lnet/minecraft/client/resources/sounds/TickableSoundInstance;)V")
    private void bons$queueTickingSound(TickableSoundInstance sound, Operation<Void> original) {
        boolean turn = this.bons$turns.enter(sound);
        try {
            original.call(sound);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** tick, with everything the sounds do in it */
    @WrapMethod(method = "m_120302_(Z)V")
    private void bons$tick(boolean paused, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(paused);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** isActive */
    @WrapMethod(method = "m_120305_(Lnet/minecraft/client/resources/sounds/SoundInstance;)Z")
    private boolean bons$isActive(SoundInstance sound, Operation<Boolean> original) {
        boolean turn = this.bons$turns.enter();
        try {
            return original.call(sound);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** stop(sound) */
    @WrapMethod(method = "m_120274_(Lnet/minecraft/client/resources/sounds/SoundInstance;)V")
    private void bons$stop(SoundInstance sound, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(sound);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** stop(name, category) */
    @WrapMethod(method = "m_120299_(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/sounds/SoundSource;)V")
    private void bons$stopNamed(ResourceLocation name, SoundSource category, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(name, category);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** stopAll */
    @WrapMethod(method = "m_120311_()V")
    private void bons$stopAll(Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call();
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** updateCategoryVolume */
    @WrapMethod(method = "m_120260_(Lnet/minecraft/sounds/SoundSource;F)V")
    private void bons$updateCategoryVolume(SoundSource category, float volume, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(category, volume);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** requestPreload */
    @WrapMethod(method = "m_120272_(Lnet/minecraft/client/resources/sounds/Sound;)V")
    private void bons$requestPreload(Sound sound, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(sound);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** addEventListener */
    @WrapMethod(method = "m_120295_(Lnet/minecraft/client/sounds/SoundEventListener;)V")
    private void bons$addEventListener(SoundEventListener listener, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(listener);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** removeEventListener */
    @WrapMethod(method = "m_120307_(Lnet/minecraft/client/sounds/SoundEventListener;)V")
    private void bons$removeEventListener(SoundEventListener listener, Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call(listener);
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** reload */
    @WrapMethod(method = "m_120239_()V")
    private void bons$reload(Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call();
        } finally {
            this.bons$turns.leave(turn);
        }
    }

    /** destroy */
    @WrapMethod(method = "m_120304_()V")
    private void bons$destroy(Operation<Void> original) {
        boolean turn = this.bons$turns.enter();
        try {
            original.call();
        } finally {
            this.bons$turns.leave(turn);
        }
    }
}
