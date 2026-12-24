package bons.furious.patch.datapack_selectors;

import bons.furious.guard.Declared;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodType;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): whether any entity seen so far has its own getTags (m_19880_) or
 * getScoreboardName (m_6302_). Vanilla calls both on the way to a selector's scores predicate; the gate skips those calls, so
 * it only works while they are vanilla's plain getters: Entity's, or Player's getScoreboardName over Player's getGameProfile
 * (m_36316_). EntityLookup.add reports every entity that enters a level (EntityLookupWatchMixin); the first one of another
 * kind, or of a class that cannot be asked, ends the gate for this run of the game (selectors then scan as before). Before the
 * first report the gate does not work either, so a missing hook can only mean the original scan.
 */
public final class NameWatch {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MethodType NAME = MethodType.methodType(String.class), TAGS = MethodType.methodType(Set.class),
            PROFILE = MethodType.methodType(GameProfile.class);
    private static volatile boolean seen, own;

    private static final ClassValue<Boolean> OWN = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (!Declared.inherits(type, Entity.class, "m_19880_", TAGS)) return true;
            Class<?> name = Declared.by(type, Entity.class, "m_6302_", NAME);
            return name != Entity.class && !(name == Player.class && Declared.inherits(type, Player.class, "m_36316_", PROFILE));
        }
    };

    private NameWatch() {
    }

    /** EntityLookup.add, before the entity is filed. */
    public static void added(Object entity) {
        if (own) return;
        if (entity instanceof Entity e && OWN.get(e.getClass())) {
            own = true;
            LOGGER.info("Bons and Furious: vanilla_selector_score_gate stands down (entity class {} has its own tags or scoreboard name)",
                    e.getClass().getName());
        }
        if (!seen) seen = true;
    }

    static boolean clear() {
        return seen && !own;
    }

    public static boolean standsDown() {
        return own;
    }
}
