package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.OrderedNames;
import bons.furious.patch.vanilla_sound_start.SoundNames;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_sound_start_no_wait (Sound Physics Remastered 1.4.8, client, only when installed): SoundPhysics.setLastSoundCategoryAndName, called
 * for a sound that started early, is made by the sound thread at that sound's place in its queue (SoundNames). Every other call runs
 * as it is. Carries none of Sound Physics' code.
 */
@Pseudo
@Mixin(targets = "com.sonicether.soundphysics.SoundPhysics", remap = false)
public abstract class SoundPhysicsNamesMixin implements OrderedNames {
    @Inject(method = "setLastSoundCategoryAndName(Lnet/minecraft/sounds/SoundSource;Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1,
            allow = 1)
    private static void bons$inOrder(SoundSource category, String name, CallbackInfo ci) {
        if (SoundNames.later(category, name)) ci.cancel();
    }
}
