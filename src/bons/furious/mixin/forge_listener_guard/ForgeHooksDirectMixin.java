package bons.furious.mixin.forge_listener_guard;

import bons.furious.patch.forge_listener_guard.DirectPost;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_event_direct_calls (Forge 1.20.1-47.4.28, both sides): the frequent events of living entities that ForgeHooks posts
 * (attack attempts, breathing, choosing a target, jumping) and vanilla's game events. Each
 * MinecraftForge.EVENT_BUS.post(event) is handed to DirectPost.post (as ForgeGuiDirectMixin). onLivingBreathe also posts the
 * rare LivingDrownEvent, which stays with Forge.
 */
@Mixin(value = ForgeHooks.class, priority = 1500, remap = false)
public abstract class ForgeHooksDirectMixin {
    @WrapOperation(method = "onLivingAttack(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)Z", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directLivingAttack(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.LIVING_ATTACK, bus, event, original);
    }

    @WrapOperation(method = "onLivingBreathe(Lnet/minecraft/world/entity/LivingEntity;II)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directLivingBreathe(IEventBus bus, Event event, Operation<Boolean> original) {
        return event instanceof LivingBreatheEvent ? DirectPost.post(DirectPost.LIVING_BREATHE, bus, event, original) : original.call(bus, event);
    }

    @WrapOperation(method = "onLivingChangeTarget(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraftforge/event/entity/living/LivingChangeTargetEvent$ILivingTargetType;)Lnet/minecraftforge/event/entity/living/LivingChangeTargetEvent;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directLivingTarget(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.LIVING_TARGET, bus, event, original);
    }

    @WrapOperation(method = "onLivingJump(Lnet/minecraft/world/entity/LivingEntity;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directLivingJump(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.LIVING_JUMP, bus, event, original);
    }

    @WrapOperation(method = "onVanillaGameEvent(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/gameevent/GameEvent;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEvent$Context;)Z", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directGameEvent(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.GAME_EVENT, bus, event, original);
    }
}
