package bons.furious.mixin.forge_listener_guard;

import bons.furious.patch.forge_listener_guard.DirectPost;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_event_direct_calls (Forge 1.20.1-47.4.28, client): the once-per-frame view events of ForgeHooksClient (camera
 * angles, fog, fog colour, field of view), the first-person hands and the player's movement input. Each
 * MinecraftForge.EVENT_BUS.post(event) is handed to DirectPost.post (as ForgeGuiDirectMixin).
 */
@Mixin(value = ForgeHooksClient.class, priority = 1500, remap = false)
public abstract class ForgeHooksClientDirectMixin {
    @WrapOperation(method = "onCameraSetup(Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/Camera;F)Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directCameraAngles(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.CAMERA_ANGLES, bus, event, original);
    }

    @WrapOperation(method = "onFogRender(Lnet/minecraft/client/renderer/FogRenderer$FogMode;Lnet/minecraft/world/level/material/FogType;Lnet/minecraft/client/Camera;FFFFLcom/mojang/blaze3d/shaders/FogShape;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directFog(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.FOG, bus, event, original);
    }

    @WrapOperation(method = "getFogColor(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IFFFF)Lorg/joml/Vector3f;", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directFogColor(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.FOG_COLOR, bus, event, original);
    }

    @WrapOperation(method = "getFieldOfView(Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/Camera;DDZ)D", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directFieldOfView(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.FIELD_OF_VIEW, bus, event, original);
    }

    @WrapOperation(method = "getFieldOfViewModifier(Lnet/minecraft/world/entity/player/Player;F)F", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directFieldOfViewModifier(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.FIELD_OF_VIEW_MODIFIER, bus, event, original);
    }

    @WrapOperation(method = "onMovementInputUpdate(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/client/player/Input;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directMovementInput(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.MOVEMENT_INPUT, bus, event, original);
    }

    @WrapOperation(method = "renderSpecificFirstPersonHand(Lnet/minecraft/world/InteractionHand;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IFFFFLnet/minecraft/world/item/ItemStack;)Z", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean bons$directFirstPersonHand(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.FIRST_PERSON_HAND, bus, event, original);
    }
}
