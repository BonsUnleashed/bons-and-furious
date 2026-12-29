package bons.furious.patch.datapack_selectors;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.slf4j.Logger;

/**
 * vanilla_selector_absent_tags (Minecraft 1.21.1 with NeoForge 21.1.252; server side incl. the integrated server, since 1.1.4). Works with the lists of vanilla_selector_type_index and the
 * tracked tag sets of vanilla_selector_tag_index; without them it does nothing.
 *
 * <p>Data packs mark a mob once they have looked at it, and every tick they ask for the ones without the mark: <code>@e[type=#some:mobs, tag=!checked]</code>. After the first
 * tick every mob has the mark, and still each of them is visited every tick to find that out. With the switch the lists of vanilla_selector_type_index also keep, for each entity
 * type and each tag asked for in this way, the entities of that type without the tag. A scan visits only those (and, as always, the entities whose class or tag set the lists
 * cannot vouch for).
 *
 * <p>Why the result is the same. The option counts only when every predicate before it came from a type= or tag= option, as for vanilla_selector_tag_index: the game asks isAlive,
 * then those, then "does not have the tag". An entity that has the tag is turned away there, and what is asked before that has no effect on anything (vanilla isAlive, getHealth,
 * getType and getTags; entities with their own are always visited). Every entity without the tag is visited in the lookup's order and gets the full chain of predicates. An entity's
 * list entry changes with its tag set (TrackedTags reports each change).
 *
 * <p>Ported to 1.21.1: the parser keeps its predicates in a list; EntitySelectorParserTagMixin follows the unbroken run of type= and tag= predicates in it. What getPredicate adds for the
 * running command (enabled features, box, distance) comes after them, as in 1.20.1.
 *
 * <p>-Dbons_and_furious.selectorAbsentTags=false switches it off at run time; .shadow=true (verification runs) compares the entities of every such scan, by identity and order, with a
 * recount over the lookup.
 */
public final class AbsentTags {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.selectorAbsentTags", "true"));
    public static final boolean SHADOW = Boolean.getBoolean("bons_and_furious.selectorAbsentTags.shadow");
    /** Scans answered from the lists of entities without the tag, and scans where walking the type lists was as short. */
    public static final AtomicLong WALKS = new AtomicLong(), TYPE_WALKS = new AtomicLong(), SHADOW_CHECKS = new AtomicLong(), SHADOW_MISMATCHES = new AtomicLong();
    private static volatile boolean announced;

    static {
        if (SHADOW) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_selector_absent_tags: scans from the lists " + WALKS.get()
                    + ", along the type lists " + TYPE_WALKS.get() + ", compared " + SHADOW_CHECKS.get() + ", different " + SHADOW_MISMATCHES.get()), "Bons and Furious absent tags summary"));
        }
    }

    private AbsentTags() {
    }

    /** EntitySelectorParser.getSelector: the selector keeps the tags of its usable tag=!X options (none: unchanged). */
    public static EntitySelector attach(EntitySelector selector, List<String> tags) {
        if (tags != null && !tags.isEmpty() && (Object) selector instanceof AbsentTagSelector holder) holder.bons$setAbsentTags(tags.toArray(new String[0]));
        return selector;
    }

    /** EntitySelector.addEntities' whole-level getEntities call, inside vanilla_selector_tag_index's wrapper: a scan with a tag list of its own (tag=X) keeps that one. */
    public static void scan(AbsentTagSelector holder, ServerLevel level, EntityTypeTest<?, ?> test, Predicate<?> predicate, List<?> out, int limit, Operation<Void> original) {
        String[] tags = holder.bons$absentTags();
        if (tags == null || !enabled || !TagIndex.enabled || !(test instanceof SelectorPrefilter.TypeFirstOption || test instanceof SingleTypeTest)) {
            original.call(level, test, predicate, out, SelectorPrefilter.boxed(limit));
            return;
        }
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: vanilla_selector_absent_tags applies (entity selectors with a tag=! visit only the entities without that tag){}", SHADOW ? " - shadow verification on" : "");
        }
        AbsentTagTest t = holder.bons$absentTagTest();
        if (t == null || t.inner != test) {
            t = new AbsentTagTest(test, tags);
            holder.bons$setAbsentTagTest(t);
        }
        original.call(level, t, predicate, out, SelectorPrefilter.boxed(limit));
    }

    static void mismatch(String what) {
        if (SHADOW_MISMATCHES.incrementAndGet() <= 20) LOGGER.warn("Bons and Furious: vanilla_selector_absent_tags shadow mismatch: {}", what);
    }

    /** The scan's type test plus the tags the entities must not have. tryCast and baseClass are the inner test's, so a lookup that does not know it gets the inner test's answers. */
    public static final class AbsentTagTest implements EntityTypeTest<Entity, Entity> {
        final EntityTypeTest<?, ?> inner;
        final String[] tags;

        AbsentTagTest(EntityTypeTest<?, ?> inner, String[] tags) {
            this.inner = inner;
            this.tags = tags;
        }

        public EntityTypeTest<?, ?> inner() {
            return this.inner;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public Entity tryCast(Entity entity) {
            return (Entity) ((EntityTypeTest) this.inner).tryCast(entity);
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public Class<? extends Entity> getBaseClass() {
            return ((EntityTypeTest) this.inner).getBaseClass();
        }
    }
}