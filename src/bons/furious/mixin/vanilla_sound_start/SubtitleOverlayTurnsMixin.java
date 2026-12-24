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
 * vanilla_sound_engine_one_thread_at_a_time (Minecraft 1.20.1 SubtitleOverlay, client): a start adds its subtitle to the list the game draws from, inside
 * SoundEngine.play. So while subtitles are switched on, drawing them takes the engine's turn; with subtitles off the list is not drawn, and render stays as it
 * is. Adding one takes its turn, too: Create and Immersive Engineering call that method themselves. Carries none of Minecraft's code.
 */
@Mixin(value = SubtitleOverlay.class, remap = false)
public abstract class SubtitleOverlayTurnsMixin {
    @Shadow
    @Final
    private Minecraft f_94637_;
    /** The display listens to the engine. */
    @Shadow
    private boolean f_94639_;

    /** render */
    @WrapMethod(method = "m_280227_(Lnet/minecraft/client/gui/GuiGraphics;)V")
    private void bons$render(GuiGraphics graphics, Operation<Void> original) {
        if (!this.f_94639_ && !this.f_94637_.f_91066_.m_231825_().m_231551_()) {
            original.call(graphics);
            return;
        }
        EngineTurns turns = ((EngineTurnOwner) this.f_94637_.m_91106_()).bons$turns();
        boolean turn = turns.enter();
        try {
            original.call(graphics);
        } finally {
            turns.leave(turn);
        }
    }

    /** onPlaySound: adds a subtitle or renews it */
    @WrapMethod(method = "m_6985_(Lnet/minecraft/client/resources/sounds/SoundInstance;Lnet/minecraft/client/sounds/WeighedSoundEvents;)V")
    private void bons$onPlaySound(SoundInstance sound, WeighedSoundEvents events, Operation<Void> original) {
        EngineTurns turns = ((EngineTurnOwner) this.f_94637_.m_91106_()).bons$turns();
        boolean turn = turns.enter();
        try {
            original.call(sound, events);
        } finally {
            turns.leave(turn);
        }
    }
}
