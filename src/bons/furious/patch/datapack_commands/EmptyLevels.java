package bons.furious.patch.datapack_commands;

import bons.pure.terrain.MixinCensus;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import org.slf4j.Logger;

/**
 * vanilla_selector_empty_levels (Minecraft 1.20.1 on Forge 47.4.28, server side incl. the integrated server, since 1.1.4).
 *
 * <p>An entity selector that is not tied to a place (<code>@e[tag=x]</code>) asks every dimension one after another (EntitySelector.findEntitiesRaw, m_245733_, calls addEntities,
 * m_121154_, for each). In a pack with dozens of dimensions nearly all of them hold no loaded entity at any moment, and data packs ask such questions many times a tick. A
 * dimension whose list of loaded entities (EntityLookup.byId, the list that scan walks) is empty is left out.
 *
 * <p>Why the answer is the same: for a selector without a box, addEntities only walks that list and adds what passes. An empty list adds nothing, whatever the selector asks for. A
 * selector with a box keeps the original call, because there Forge also looks at the parts of multipart entities.
 *
 * <p>Each level remembers its list, which it keeps for its whole life (four final fields lead to it), so asking a dimension is two reads instead of a walk through its entity
 * manager, getter, lookup and list.
 *
 * <p>-Dbons_and_furious.selectorEmptyLevels=false switches it off at run time; .metrics=true counts; .verify=true asks the level for all its entities whenever it is left out.
 */
public final class EmptyLevels {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.selectorEmptyLevels", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.selectorEmptyLevels.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.selectorEmptyLevels.metrics");
    public static final AtomicLong ASKED = new AtomicLong(), LEFT_OUT = new AtomicLong(), WRONG = new AtomicLong();
    /** What a level remembers when its list is not known: a list that is never empty, so the level is always asked. */
    private static final Int2ObjectMap<?> UNKNOWN = Int2ObjectMaps.singleton(0, "unknown");

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_selector_empty_levels: dimensions asked " + ASKED.get()
                    + ", without any entity and left out " + LEFT_OUT.get() + (VERIFY ? ", left out with an entity in them " + WRONG.get() : "")), "Bons and Furious empty levels summary"));
        }
    }

    /** Knows the list of loaded entities that a whole-level scan walks: the lookup that owns it, the getter that holds the lookup, and the level, which remembers it. */
    public interface Loaded {
        Int2ObjectMap<?> bons$loaded();
    }

    private EmptyLevels() {
    }

    private static final class Alone {
        static final boolean YES = Neighbours.clear("vanilla_selector_empty_levels", EntitySelector.class, LevelEntityGetterAdapter.class, EntityLookup.class) && scanIsAsMade();

        /** ServerLevel is changed by dozens of mods; here only what they do to its entity scans (every one takes an EntityTypeTest) matters. */
        private static boolean scanIsAsMade() {
            String who = MixinCensus.unknownTaking(ServerLevel.class, EntityTypeTest.class);
            if (who != null) LOGGER.info("Bons and Furious: vanilla_selector_empty_levels stands aside: {} also changes the entity scans of ServerLevel", who);
            return who == null;
        }
    }

    /** The list a level's scans walk, for the level to remember (never null). */
    public static Int2ObjectMap<?> look(ServerLevel level) {
        if (!Alone.YES || level.getClass() != ServerLevel.class) return UNKNOWN;
        Object getter = level.m_142646_();
        Int2ObjectMap<?> list = getter != null && getter.getClass() == LevelEntityGetterAdapter.class && getter instanceof Loaded known ? known.bons$loaded() : null;
        return list == null ? UNKNOWN : list;
    }

    /** One dimension's turn in a selector without a box: false when there is nothing in it to walk. */
    public static boolean worthAsking(ServerLevel level) {
        if (!enabled) return true;
        if (METRICS) ASKED.incrementAndGet();
        if (!((Loaded) level).bons$loaded().isEmpty()) return true;
        if (METRICS) LEFT_OUT.incrementAndGet();
        if (VERIFY && level.m_8583_().iterator().hasNext()) {
            if (WRONG.incrementAndGet() <= 20) LOGGER.error("Bons and Furious: vanilla_selector_empty_levels left out {}, which has entities", level.m_46472_().m_135782_());
            return true;
        }
        return false;
    }
}