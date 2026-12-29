package bons.furious.patch.create_coo49;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch create_idle_behaviour_tick_skip (Create 6.0.10 for Minecraft 1.21.1, both sides). Exact variant.
 *
 * SmartBlockEntity.tick (every Create block entity, every tick, both sides) ends with forEachBehaviour(
 * BlockEntityBehaviour::tick): one megamorphic tick() call per behaviour. BlockEntityBehaviour's own tick() only counts a
 * private lazyTickCounter down and, every lazyTickRate + 1 ticks, calls lazyTick(), which is empty in the base class.
 * Most behaviour classes override neither (scroll values, filters, links, brackets, advancements, computer access, ...):
 * for them the call does nothing but move that private counter.
 *
 * The switch walks the same collection (getAllBehaviours().forEach, so order, a behaviour list changed during the walk and
 * exceptions behave exactly as before) and calls tick() only on behaviours whose runtime class overrides tick() or
 * lazyTick() somewhere below BlockEntityBehaviour (decided once per class, kept in a byte on each behaviour). Applies only
 * to block entity classes that keep SmartBlockEntity's forEachBehaviour and getAllBehaviours (decided once per class, kept
 * in a byte on each block entity); others run the original.
 * The one internal difference (exact variant): an idle behaviour's private lazy-tick countdown no longer moves. Only
 * BlockEntityBehaviour.tick and setLazyTickRate touch it, and what it gates (the base lazyTick) is empty, so nothing
 * observable changes. Runtime flag -Dbons_and_furious.createIdleBehaviourTickSkip=false. Create is MIT; no Create code is
 * carried.
 */
public final class IdleBehaviours {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.createIdleBehaviourTickSkip", "true"));
    private static volatile boolean announced;

    private static final MethodType STEP = MethodType.methodType(void.class), WALK = MethodType.methodType(void.class, Consumer.class), ALL = MethodType.methodType(Collection.class);

    /** True when the behaviour class (or a superclass below BlockEntityBehaviour) declares tick() or lazyTick(). */
    private static final ClassValue<Boolean> ACTIVE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, BlockEntityBehaviour.class, "tick", STEP) || overrides(type, BlockEntityBehaviour.class, "lazyTick", STEP);
        }
    };

    /** True when the block entity class (or a superclass below SmartBlockEntity) declares forEachBehaviour or getAllBehaviours. */
    private static final ClassValue<Boolean> OWN_WALK = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return overrides(type, SmartBlockEntity.class, "forEachBehaviour", WALK) || overrides(type, SmartBlockEntity.class, "getAllBehaviours", ALL);
        }
    };

    /**
     * Does an object of this type run its own version of a method of base? Asks for this one method by name (1.1.5): listing a class's
     * methods, as up to 1.1.4, loads every type any of them names. Clockwork's propeller bearing names its client-only sound, so a
     * dedicated server logged an error with a stack trace once per start.
     */
    private static boolean overrides(Class<?> type, Class<?> base, String name, MethodType signature) {
        try {
            MethodHandles.Lookup in = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
            return in.revealDirect(in.findVirtual(type, name, signature)).getDeclaringClass() != base;
        } catch (Throwable t) {              // cannot be asked here: the class's list of methods decides
            return lists(type, base, name, signature.parameterCount());
        }
    }

    private static boolean lists(Class<?> type, Class<?> base, String name, int parameters) {
        try {
            for (Class<?> c = type; c != null && c != base; c = c.getSuperclass())
                for (Method m : c.getDeclaredMethods()) if (m.getParameterCount() == parameters && m.getName().equals(name)) return true;
            return false;
        } catch (Throwable t) {              // a class whose methods cannot be listed: always ticked, the original walk runs
            return true;
        }
    }

    /** The tick walk: active behaviours tick, idle ones are passed over. */
    public static final Consumer<BlockEntityBehaviour> GATED_TICK = b -> {
        if (!((IdleBehaviourState) b).bons$idleBehaviour()) b.tick();
    };

    private IdleBehaviours() {
    }

    /** 1 = idle class, 2 = active class (cached in the behaviour). */
    public static byte classify(Class<?> behaviour) {
        if (!announced) announce();
        return ACTIVE.get(behaviour) ? (byte) 2 : (byte) 1;
    }

    /** 1 = keeps SmartBlockEntity's walk (the switch applies), 2 = its own walk (the original runs). */
    public static byte classifyEntity(Class<?> blockEntity) {
        return OWN_WALK.get(blockEntity) ? (byte) 2 : (byte) 1;
    }

    private static synchronized void announce() {
        if (announced) return;
        announced = true;
        LOGGER.info("Bons and Furious: create_idle_behaviour_tick_skip: Create behaviours that do nothing on tick are no longer ticked");
    }
}
