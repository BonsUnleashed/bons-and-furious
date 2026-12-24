package bons.furious.mixin.forge_listener_guard;

import bons.furious.patch.forge_listener_guard.DirectPost;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_event_direct_calls (Forge 1.20.1-47.4.28, client): the events ForgeGui posts while it draws the HUD: before and after
 * every HUD element (pre, post), before and after the whole HUD (render = m_280421_, two posts) and the text lines
 * (renderHUDText). Each MinecraftForge.EVENT_BUS.post(event) is handed to DirectPost.post with its site number (MixinExtras
 * @WrapOperation; the original operation is called whenever the switch does not run the array's code). Only the post call
 * itself is replaced by its equal, so whatever other mods change around it stays as it is; where one of them wraps or replaces
 * the call itself, the original operation is always called (DirectSites). Priority 1500 and require = 0 as in
 * ForgeEventFactoryPostMixin.
 */
@Mixin(value = ForgeGui.class, priority = 1500, remap = false)
public abstract class ForgeGuiDirectMixin {
    @WrapOperation(method = "pre(Lnet/minecraftforge/client/gui/overlay/NamedGuiOverlay;Lnet/minecraft/client/gui/GuiGraphics;)Z", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private boolean bons$directElementPre(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.HUD_ELEMENT_PRE, bus, event, original);
    }

    @WrapOperation(method = "post(Lnet/minecraftforge/client/gui/overlay/NamedGuiOverlay;Lnet/minecraft/client/gui/GuiGraphics;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private boolean bons$directElementPost(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.HUD_ELEMENT_POST, bus, event, original);
    }

    @WrapOperation(method = "m_280421_(Lnet/minecraft/client/gui/GuiGraphics;F)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private boolean bons$directHud(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(event instanceof RenderGuiEvent.Pre ? DirectPost.HUD_PRE : DirectPost.HUD_POST, bus, event, original);
    }

    @WrapOperation(method = "renderHUDText(IILnet/minecraft/client/gui/GuiGraphics;)V", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private boolean bons$directHudText(IEventBus bus, Event event, Operation<Boolean> original) {
        return DirectPost.post(DirectPost.HUD_TEXT, bus, event, original);
    }
}
