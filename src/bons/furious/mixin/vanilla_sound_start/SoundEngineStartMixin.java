package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EarlyHandleFuture;
import bons.furious.patch.vanilla_sound_start.EngineTurns;
import bons.furious.patch.vanilla_sound_start.SoundNeighbours;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_sound_start_no_wait (Minecraft 1.20.1 + Forge 47.4.16 SoundEngine, client): SoundEngine.play (m_120312_) takes its handle
 * from EarlyHandleFuture.handleNow() instead of join(); any other future is joined as before. Carries none of Minecraft's code.
 */
@Mixin(value = SoundEngine.class, remap = false)
public abstract class SoundEngineStartMixin {
    @WrapOperation(method = "m_120312_(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", require = 1, allow = 1,
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
    private Object bons$handleNow(CompletableFuture<?> request, Operation<Object> original, @Local(argsOnly = true) SoundInstance sound) {
        return request instanceof EarlyHandleFuture early ? early.handleNow(SoundNeighbours.clear(sound, EngineTurns.alone(this))) : original.call(request);
    }
}