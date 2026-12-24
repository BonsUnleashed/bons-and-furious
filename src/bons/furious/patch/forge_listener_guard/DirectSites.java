package bons.furious.patch.forge_listener_guard;

import bons.pure.terrain.MixinCensus;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * forge_event_direct_calls: this switch's own post sites (DirectPost's 12-31; 0-11 are in {@link Sites}) and whether another
 * mod has the post call there in its hands. Read by {@link ListenerGuardPlugin} once every mod's mixins are merged into the
 * class.
 *
 * Whatever another mod does around the call stays as it is, because our wrapper only puts an equal call in its place. But a mod
 * that wraps or replaces the call itself (@WrapOperation, @Redirect) may be what our wrapper is given as "the original", and
 * calling the listeners directly would pass that mod by. At such a site the original is always called. An injector of a kind
 * this class does not know counts as one that replaces the call.
 *
 * Kept free of game classes: it is loaded while Forge's classes are being transformed.
 */
public final class DirectSites {
    static final int FIRST = 12;
    private static final String GUI = "net/minecraftforge/client/gui/overlay/ForgeGui", RENDER = "m_280421_";
    /** site - FIRST -> {class, method}; ForgeGui.render has two of them. */
    static final String[][] METHODS = {
            {GUI, "pre"}, {GUI, "post"}, {GUI, RENDER}, {GUI, RENDER}, {GUI, "renderHUDText"},
            {Sites.HOOKS_CLIENT, "onCameraSetup"}, {Sites.HOOKS_CLIENT, "onFogRender"}, {Sites.HOOKS_CLIENT, "getFogColor"}, {Sites.HOOKS_CLIENT, "getFieldOfView"},
            {Sites.HOOKS_CLIENT, "getFieldOfViewModifier"}, {Sites.HOOKS_CLIENT, "onMovementInputUpdate"}, {Sites.HOOKS_CLIENT, "renderSpecificFirstPersonHand"},
            {Sites.HOOKS, "onLivingAttack"}, {Sites.HOOKS, "onLivingBreathe"}, {Sites.HOOKS, "onLivingChangeTarget"}, {Sites.HOOKS, "onLivingJump"}, {Sites.HOOKS, "onVanillaGameEvent"},
            {Sites.EFF, "canEntityDespawn"}, {Sites.EFF, "gatherCapabilities"}, {Sites.EFF, "onStartEntityTracking"}};
    /** By site number. Written once per class before the class can be used. */
    static final boolean[] FOREIGN = new boolean[FIRST + METHODS.length];
    private static final String INJECTION = "Lorg/spongepowered/asm/mixin/injection/", EXTRAS = "Lcom/llamalad7/mixinextras/injector/";
    /** Injectors that leave the call where it is and work before, after or around it. */
    private static final Set<String> AROUND = Set.of(INJECTION + "Inject;", INJECTION + "ModifyArg;", INJECTION + "ModifyArgs;", INJECTION + "ModifyVariable;", INJECTION + "ModifyConstant;",
            EXTRAS + "ModifyExpressionValue;", EXTRAS + "ModifyReturnValue;", EXTRAS + "ModifyReceiver;", EXTRAS + "WrapWithCondition;", EXTRAS + "v2/WrapWithCondition;", EXTRAS + "wrapmethod/WrapMethod;");
    private static final Set<String> POST = Set.of("post");

    private DirectSites() {}

    /** Sets FOREIGN for the sites of this class. Public for the offline harness. */
    public static void inspect(ClassNode target) {
        for (int i = 0; i < METHODS.length; i++) {
            if (!METHODS[i][0].equals(target.name)) continue;
            String by = by(target, METHODS[i][1]);
            if (by == null) continue;
            FOREIGN[FIRST + i] = true;
            LogManager.getLogger("Bons and Furious").info("Bons and Furious: {} steps aside at {}.{}: {} handles the call that posts the event",
                    DirectPost.KEY, target.name.substring(target.name.lastIndexOf('/') + 1), METHODS[i][1], by);
        }
    }

    /** The class could not be read: every site in it calls the original. */
    static void unreadable(String owner) {
        for (int i = 0; i < METHODS.length; i++) if (METHODS[i][0].equals(owner)) FOREIGN[FIRST + i] = true;
    }

    /** Another mod's mixin that may stand between our wrapper and the bus in this method, or null. */
    private static String by(ClassNode target, String method) {
        // an annotation keeps the names of the mod's source: Mojang and Yarn both call m_280421_ "render"
        Set<String> names = method.equals(RENDER) ? Set.of(RENDER, "render") : Set.of(method);
        for (MethodNode h : target.methods) {
            String mixin = ListenerGuardPlugin.mergedBy(h);
            if (mixin == null || mixin.startsWith(ListenerGuardPlugin.OURS)) continue;
            for (List<AnnotationNode> l : java.util.Arrays.asList(h.visibleAnnotations, h.invisibleAnnotations)) {
                if (l == null) continue;
                for (AnnotationNode a : l) if (!AROUND.contains(a.desc) && selects(a, names) && mayBePost(a)) return mixin + " (" + ListenerGuardPlugin.simple(a.desc) + ")";
            }
        }
        return null;
    }

    private static boolean selects(AnnotationNode a, Set<String> names) {
        if (value(a, "method") instanceof List<?> l) for (Object s : l) if (!(s instanceof String n) || MixinCensus.selects(n, names)) return true;
        return value(a, "target") instanceof List<?> l && !l.isEmpty();
    }

    /** Can this injector's place be the IEventBus.post call? */
    private static boolean mayBePost(AnnotationNode a) {
        Object at = value(a, "at");
        List<?> places = at instanceof List<?> l ? l : at == null ? List.of() : List.of(at);
        if (places.isEmpty()) return value(a, "constant") == null;
        for (Object p : places) if (!(p instanceof AnnotationNode n) || !(value(n, "target") instanceof String t) || MixinCensus.selects(t, POST)) return true;
        return false;
    }

    private static Object value(AnnotationNode a, String name) {
        for (int i = 0; a.values != null && i + 1 < a.values.size(); i += 2) if (name.equals(a.values.get(i))) return a.values.get(i + 1);
        return null;
    }
}
