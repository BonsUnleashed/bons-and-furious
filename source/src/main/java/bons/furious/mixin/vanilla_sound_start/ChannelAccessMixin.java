package bons.furious.mixin.vanilla_sound_start;

import bons.furious.patch.vanilla_sound_start.EarlyHandleFuture;
import bons.furious.patch.vanilla_sound_start.PoolFree;
import bons.furious.patch.vanilla_sound_start.SoundRoom;
import bons.furious.patch.vanilla_sound_start.SoundRoomOwner;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_sound_start_no_wait (Minecraft 1.21.1, client): ChannelAccess.createHandle returns an EarlyHandleFuture, which is an
 * ordinary CompletableFuture for everyone but SoundEngine.play; its task on the sound thread (lambda$createHandle$0) uses the handle play already
 * holds, if any; clear forgets the requests dropped with the queue. Carries none of Minecraft's code.
 */
@Mixin(value = ChannelAccess.class, remap = false)
public abstract class ChannelAccessMixin implements SoundRoomOwner {
    @Shadow
    @Final
    Library library;

    @Unique
    private volatile SoundRoom bons$room = new SoundRoom();

    @WrapOperation(method = "createHandle", at = @At(value = "NEW", target = "()Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<ChannelAccess.ChannelHandle> bons$request(Operation<CompletableFuture<ChannelAccess.ChannelHandle>> original,
                                                                       @Local(argsOnly = true) Library.Pool pool) {
        return new EarlyHandleFuture((ChannelAccess) (Object) this, pool, this.bons$room);
    }

    @WrapOperation(method = "lambda$createHandle$0", at = @At(value = "NEW",
            target = "(Lnet/minecraft/client/sounds/ChannelAccess;Lcom/mojang/blaze3d/audio/Channel;)Lnet/minecraft/client/sounds/ChannelAccess$ChannelHandle;"))
    private ChannelAccess.ChannelHandle bons$sameHandle(ChannelAccess access, Channel channel, Operation<ChannelAccess.ChannelHandle> original,
                                                        @Local(argsOnly = true) CompletableFuture<ChannelAccess.ChannelHandle> request) {
        ChannelAccess.ChannelHandle made = original.call(access, channel);
        return request instanceof EarlyHandleFuture early ? early.adopt(made, channel) : made;
    }

    @Inject(method = "clear", at = @At("RETURN"))
    private void bons$forget(CallbackInfo ci) {
        this.bons$room = new SoundRoom();
    }

    @Override
    public int bons$freeNow(Library.Pool pool) {
        return ((PoolFree) this.library).bons$free(pool);
    }
}