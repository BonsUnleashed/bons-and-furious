package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EngineTurnOwner;
import bons.furious.patch.vanilla_sound_start.EngineTurns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.SubtitleOverlay;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * vanilla_sound_engine_one_thread_at_a_time (Minecraft 1.21.1 SubtitleOverlay, client): a start adds its subtitle to the list the game draws from, inside
 * SoundEngine.play. So while subtitles are switched on, drawing them takes the engine's turn; with subtitles off the list is not drawn, and render stays as it
 * is. Adding one takes its turn, too, because other mods call that method themselves. Carries none of Minecraft's code.
 * Ported to 1.21.1: onPlaySound has a third argument, the distance the sound is heard at.
 */
@Mixin(value = SubtitleOverlay.class, remap = false)
public abstract class SubtitleOverlayTurnsMixin {
    @Shadow
    @Final
    private Minecraft minecraft;
    /** The display listens to the engine. */
    @Shadow
    private boolean isListening;

    /** render */
    @WrapMethod(method = "render(Lnet/minecraft/client/gui/GuiGraphics;)V")
    private void bons$render(GuiGraphics graphics, Operation<Void> original) {
        if (!this.isListening && !this.minecraft.options.showSubtitles().get()) {
            original.call(graphics);
            return;
        }
        EngineTurns turns = ((EngineTurnOwner) this.minecraft.getSoundManager()).bons$turns();
        boolean turn = turns.enter();
        try {
            original.call(graphics);
        } finally {
            turns.leave(turn);
        }
    }

    /** onPlaySound: adds a subtitle or renews it */
    @WrapMethod(method = "onPlaySound(Lnet/minecraft/client/resources/sounds/SoundInstance;Lnet/minecraft/client/sounds/WeighedSoundEvents;F)V")
    private void bons$onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range, Operation<Void> original) {
        EngineTurns turns = ((EngineTurnOwner) this.minecraft.getSoundManager()).bons$turns();
        boolean turn = turns.enter();
        try {
            original.call(sound, events, range);
        } finally {
            turns.leave(turn);
        }
    }
}
