package bons.furious.patch.simplyswords_coo49;

import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.sweenus.simplyswords.api.IncapacitatingStatusEffectRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch simplyswords_incapacitated_lockfree (Simply Swords 1.70.2-1.21.1, both sides).
 *
 * Simply Swords asks IncapacitatingStatusEffectRegistry.isIncapacitated(entity) several times per living entity per tick
 * on each side (its LivingEntity, Mob and player mixins, plus ability and network code). The method is a static
 * synchronized one: every call enters the registry's class monitor (in singleplayer the client thread and the integrated
 * server thread share it), and once an addon has registered an effect it also builds an effect stream per call. Only
 * register(id) ever changes the registry's set (the field is private; the class declares register, isIncapacitated, its
 * stream lambda and registeredEffects only, which the guard fingerprints).
 *
 * The switch keeps an immutable copy of that set, republished by register at its RETURN while register still holds the
 * monitor (a volatile write), and answers isIncapacitated without the monitor: a null entity or an empty set -> false
 * (the original's first test); otherwise the entity's active effects in their own iteration order, each effect's
 * registry key (BuiltInRegistries.MOB_EFFECT.getKey of the effect holder's value, as the original's lambda asks it)
 * tested against the copy with the same Set.contains semantics, stopping at the first hit (the original's anyMatch: same
 * registry lookups, same answer). Exact: the copy always equals the set after the latest completed register, and a read
 * racing a register sees the set before or after it, as with the lock. The copy starts empty, as the set does (the mixin
 * applies when the class loads, before register can run).
 * The effects are the entity's live map, and one caller does not own it: Simply Swords also asks at the head of three packet
 * handlers (swing, player action, entity interaction). Minecraft enters those on the network thread first and only then
 * hands the packet to the server thread, so the server thread can change the player's effects during the walk. Until 1.1.4
 * (1.1.2 for Minecraft 1.21.1) the ConcurrentModificationException of that moment disconnected the player. Simply Swords' own
 * walk has the same race: its lock does not cover the entity's map. Now a walk that meets such a change starts again, TRIES
 * walks in all, and then the answer is false: the handler runs once more on the server thread and asks again there. All three
 * ways to an answer (lock-free, flag off, shadow mode) take this walk; shadow mode compares nothing when a walk gave up.
 * With the runtime flag off (-Dbons_and_furious.simplyswordsIncapacitatedLockfree=false) the check runs under the class
 * monitor against the registry's own set, as before. Shadow mode (.shadow=true) runs that locked check next to every
 * lock-free answer and logs up to 20 mismatches. Simply Swords' licence (Timefall Development License) is not ours: no
 * Simply Swords code is carried; the check is our own loop.
 */
public final class IncapacitatedSnapshot {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.simplyswordsIncapacitatedLockfree", "true"));
    public static final boolean SHADOW = Boolean.getBoolean("bons_and_furious.simplyswordsIncapacitatedLockfree.shadow");
    public static final AtomicLong SHADOW_CHECKS = new AtomicLong();
    public static final AtomicLong SHADOW_MISMATCHES = new AtomicLong();
    private static final Set<ResourceLocation> EMPTY = Set.of();
    /** Walks over one entity's effects before the check gives up on a map that changes under every one of them. */
    private static final int TRIES = 4;
    /** The registry's set after the latest completed register (never null; HashSet.contains(null) is false like the original's). */
    private static volatile Set<ResourceLocation> snapshot = EMPTY;
    private static volatile boolean announced;

    private IncapacitatedSnapshot() {
    }

    /** Called at RETURN of register, inside its class monitor. */
    public static void publish(Set<ResourceLocation> effects) {
        snapshot = effects.isEmpty() ? EMPTY : new HashSet<>(effects);
    }

    /** The answer of IncapacitatingStatusEffectRegistry.isIncapacitated(entity). */
    public static boolean isIncapacitated(LivingEntity entity, Set<ResourceLocation> effects) {
        if (!enabled) {
            synchronized (IncapacitatingStatusEffectRegistry.class) {
                return check(entity, effects) == Boolean.TRUE;
            }
        }
        Set<ResourceLocation> ids = snapshot;
        Boolean answer = check(entity, ids);
        if (SHADOW) shadow(entity, effects, answer);
        else if (!announced && !ids.isEmpty()) announce();
        return answer == Boolean.TRUE;
    }

    /** TRUE or FALSE; null when the effects changed under every walk. */
    private static Boolean check(LivingEntity entity, Set<ResourceLocation> effects) {
        return entity == null || effects.isEmpty() ? Boolean.FALSE : anyRegistered(entity, effects);
    }

    private static Boolean anyRegistered(LivingEntity entity, Set<ResourceLocation> ids) {
        for (int i = 0; i < TRIES; ++i) {
            try {
                for (MobEffectInstance instance : entity.getActiveEffects()) {
                    if (ids.contains(BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value()))) return Boolean.TRUE;
                }
                return Boolean.FALSE;
            } catch (ConcurrentModificationException | NoSuchElementException | IndexOutOfBoundsException | NullPointerException changed) {
                // another thread changed the effects during this walk (vanilla's HashMap throws the first; a map another mod puts there may throw the others)
            }
        }
        return null;
    }

    private static void shadow(LivingEntity entity, Set<ResourceLocation> effects, Boolean answer) {
        Boolean original;
        synchronized (IncapacitatingStatusEffectRegistry.class) {
            original = check(entity, effects);
        }
        SHADOW_CHECKS.incrementAndGet();
        if (original != null && answer != null && original != answer) {
            long n = SHADOW_MISMATCHES.incrementAndGet();
            if (n <= 20) LOGGER.warn("Bons and Furious: simplyswords_incapacitated_lockfree shadow mismatch #{}: {} answered {}, the locked check {}",
                    n, entity, answer, original);
        }
    }

    private static synchronized void announce() {
        if (announced) return;
        announced = true;
        LOGGER.info("Bons and Furious: simplyswords_incapacitated_lockfree: Simply Swords' incapacitation check runs without its lock ({} effect(s) registered)",
                snapshot.size());
    }
}
