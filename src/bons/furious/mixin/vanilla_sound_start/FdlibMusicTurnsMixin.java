package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EngineTurnOwner;
import bons.furious.patch.vanilla_sound_start.EngineTurns;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * vanilla_sound_engine_one_thread_at_a_time (FDLib 1.0.9, client, only when installed): FDLib's music system walks through the sound engine's map of playing
 * sounds itself, from its first music on in every tick until the game is closed. The whole method takes the engine's turn. Carries none of FDLib's code.
 * No guard line for it: a turn around that method is right whatever it does, and another FDLib build must not switch off the rest. Without the method nothing
 * is injected (require = 0, expect = 0).
 */
@Pseudo
@Mixin(targets = "com.finderfeed.fdlib.systems.music.FDMusicSystem", remap = false)
public abstract class FdlibMusicTurnsMixin {
    @WrapMethod(method = "muteAllMusicBesidesFDMusic()V", require = 0, expect = 0)
    private static void bons$muteAllMusic(Operation<Void> original) {
        EngineTurns turns = ((EngineTurnOwner) Minecraft.m_91087_().m_91106_()).bons$turns();
        boolean turn = turns.enter();
        try {
            original.call();
        } finally {
            turns.leave(turn);
        }
    }
}
