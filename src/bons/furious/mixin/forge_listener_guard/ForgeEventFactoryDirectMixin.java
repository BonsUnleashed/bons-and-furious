package bons.furious.mixin.forge_listener_guard;

import bons.furious.patch.forge_listener_guard.DirectPost;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_event_direct_calls (Forge 1.20.1-47.4.28, both sides): three frequent events of ForgeEventFactory: may this mob
 * despawn, attaching capabilities to a new object (every item stack, entity, block entity, chunk) and a player starting to
 * see an entity. Each MinecraftForge.EVENT_BUS.post(event) is handed to DirectPost.post (as ForgeGuiDirectMixin).
 */
@Mixin(value = ForgeEventFactory.class, priority = 1500, remap = false)
public abstract class ForgeEventFactoryDirectMixin {
    @WrapOperation(method = "canEntityDespawn(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/level/ServerLevelAccessor;)Lnet/minecraftforge/eventbus/api/Event$Result;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directDespawn(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.DESPAWN, bus, event, original);
    }

    @WrapOperation(method = "gatherCapabilities(Lnet/minecraftforge/event/AttachCapabilitiesEvent;Lnet/minecraftforge/common/capabilities/ICapabilityProvider;)Lnet/minecraftforge/common/capabilities/CapabilityDispatcher;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directCapabilities(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.CAPABILITIES, bus, event, original);
    }

    @WrapOperation(method = "onStartEntityTracking(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directStartTracking(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.START_TRACKING, bus, event, original);
    }
}
