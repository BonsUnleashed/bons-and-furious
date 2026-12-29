package bons.furious.patch.datapack_selectors;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.scores.Objective;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_selector_score_gate (Minecraft 1.21.1 with NeoForge 21.1.252; server side incl. the integrated
 * server). Idea: Equivium's README (LGPL-3.0; entity selectors with scores= answered from the scoreboard), idea
 * text only; the gate, its bookkeeping and the proof are ours.
 *
 * What vanilla does. A whole-level selector such as `@e[scores={in.cd_shield=1..},predicate=...]` (no distance or box) walks
 * every loaded entity of every dimension and runs the list of predicates: Entity::isAlive, then one per option, in option
 * order. The scores option's predicate looks the entity's name up in the scoreboard: false when an objective does not exist,
 * when the entity has no score in it, or when the score is outside the range. Clock functions ask such questions many times
 * a second about something that is almost never there (a shield on cooldown, a frozen mob).
 *
 * What the switch does. Before the walk it asks the scoreboard the question the other way round: does ANY holder have a score
 * in the wanted range, for every objective the option names? If one objective does not exist or no holder's score is in range,
 * no entity can pass, whatever its name, and the walk visits only the entities vanilla_selector_type_index always visits
 * (classes with their own isAlive/getHealth/getType). Otherwise the scan runs as before.
 *  - The parser keeps the option's map when every predicate added before it came from a type= or tag= option
 *    (EntitySelectorScoresOptionMixin, EntitySelectorParserScoresMixin); a selector with a single entity type keeps none
 *    (its walk is short already).
 *  - An objective that such a selector asks about keeps a list of its scores (ScoreList), started from the scoreboard and
 *    extended whenever the scoreboard makes a score (ScoreboardMadeMixin). Values are read from the scores at the moment of asking.
 *  - The answer is computed once per EntitySelector.findEntities call and used for all of its dimensions.
 *
 * Why the result is identical. Vanilla's chain for such a selector is isAlive && (type/tag predicates) && scores && rest,
 * evaluated left to right with short circuits. When the gate says no, the scores predicate is false for every entity, so
 * vanilla selects nobody and never evaluates rest (which may draw random numbers: a predicate= option). What vanilla runs
 * before that is free of side effects for entities whose isAlive, getHealth, getType, getTags and getScoreboardName are
 * vanilla's own: entities with their own isAlive/getHealth/getType are still visited and get the full chain, and the gate
 * stands down for good once an entity whose class has its own getTags or getScoreboardName enters any level (NameWatch).
 * Assumptions: the ones vanilla_selector_type_index states, a score enters the scoreboard through getOrCreatePlayerScore or
 * loadPlayerScores (vanilla's only ways), and scores do not change while one selector walks the entities.
 *
 * Ported to 1.21.1: a score there knows neither its objective nor its holder, so the list keeps the holder with the score and
 * is fed where the scoreboard makes one; the parser keeps a list of predicates, so the unbroken run of type= and tag=
 * predicates is followed in that list.
 *
 * -Dbons_and_furious.selectorScoreGate=false switches it off at run time; .metrics=true counts and prints at JVM exit;
 * .verify=true (rigs) runs the original scan whenever the gate says no and counts scans that selected somebody.
 */
public final class ScoreGate {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.selectorScoreGate", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.selectorScoreGate.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.selectorScoreGate.metrics");
    /** Questions asked (one per selector run), questions answered no, whole-level scans cut short, and (verify) wrong ones. */
    public static final AtomicLong ASKED = new AtomicLong(), NO = new AtomicLong(), CUT = new AtomicLong(), WRONG = new AtomicLong();
    private static volatile boolean announced;

    /** The state of one findEntities call: none open (ask every time), open and not asked yet, or its answer. */
    public static final byte CLOSED = 0, OPEN = 1, MAYBE = 2, NOBODY = 3;

    /** Accepts no entity type and no entity, except the classes that are always visited (SelectorPrefilter.ownChecks). */
    private static final SelectorPrefilter.TypeFirstOption NO_TYPE = new SelectorPrefilter.TypeFirstOption(e -> false, null, null, false);

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_selector_score_gate: asked "
                    + ASKED.get() + ", nobody has such a score " + NO.get() + ", whole-level scans cut short " + CUT.get()
                    + ", stood down " + NameWatch.standsDown() + (VERIFY ? ", cut scans that select somebody " + WRONG.get() : "")),
                    "Bons and Furious selector score gate summary"));
        }
    }

    private final String[] objectives;
    private final MinMaxBounds.Ints[] ranges;

    private ScoreGate(String[] objectives, MinMaxBounds.Ints[] ranges) {
        this.objectives = objectives;
        this.ranges = ranges;
    }

    /** The scores option's own map, copied (null for an empty one, which adds no predicate). */
    public static ScoreGate of(Map<String, MinMaxBounds.Ints> scores) {
        if (scores == null || scores.isEmpty()) return null;
        String[] names = new String[scores.size()];
        MinMaxBounds.Ints[] ranges = new MinMaxBounds.Ints[names.length];
        int i = 0;
        for (Map.Entry<String, MinMaxBounds.Ints> e : scores.entrySet()) {
            names[i] = e.getKey();
            ranges[i++] = e.getValue();
        }
        return new ScoreGate(names, ranges);
    }

    /** EntitySelectorParser.getSelector: the new selector keeps the gate its parse found usable (none: unchanged). */
    public static EntitySelector attach(EntitySelector selector, ScoreGate gate, EntityType<?> singleType) {
        if (gate != null && singleType == null && (Object) selector instanceof GatedSelector holder) holder.bons$setScoreGate(gate);
        return selector;
    }

    /** EntitySelector.addEntities' whole-level getEntities call (innermost wrapper). */
    public static void scan(GatedSelector holder, ServerLevel level, EntityTypeTest<?, ?> test, Predicate<?> predicate, List<?> out, int limit,
                            Operation<Void> original) {
        ScoreGate gate = holder.bons$scoreGate();
        if (gate == null || !enabled || !NameWatch.clear()) {
            original.call(level, test, predicate, out, SelectorPrefilter.boxed(limit));
            return;
        }
        byte answer = holder.bons$scoreAnswer();
        if (answer != MAYBE && answer != NOBODY) {
            boolean maybe = gate.maybe(level.getServer());
            if (METRICS) {
                ASKED.incrementAndGet();
                if (!maybe) NO.incrementAndGet();
            }
            if (answer == OPEN) holder.bons$setScoreAnswer(maybe ? MAYBE : NOBODY);
            answer = maybe ? MAYBE : NOBODY;
        }
        if (answer == MAYBE) {
            original.call(level, test, predicate, out, SelectorPrefilter.boxed(limit));
            return;
        }
        if (!announced) announce();
        if (METRICS) CUT.incrementAndGet();
        if (VERIFY) verify(gate, level, test, predicate, out, limit, original);
        else original.call(level, NO_TYPE, predicate, out, SelectorPrefilter.boxed(limit));
    }

    /** False only when no name at all can pass the scores option now. */
    boolean maybe(MinecraftServer server) {
        if (server == null) return true;
        ServerScoreboard board = server.getScoreboard();
        int now = server.getTickCount();
        for (int i = 0; i < this.objectives.length; i++) {
            Objective objective = board.getObjective(this.objectives[i]);
            if (objective == null) return false;
            if (!((Object) objective instanceof TrackedObjective tracked)) return true;
            ScoreList scores = tracked.bons$scoreList();
            if (scores == null) tracked.bons$setScoreList(scores = new ScoreList());
            if (!scores.mayMatch(board, objective, this.ranges[i], now)) return false;
        }
        return true;
    }

    private static void verify(ScoreGate gate, ServerLevel level, EntityTypeTest<?, ?> test, Predicate<?> predicate, List<?> out, int limit,
                               Operation<Void> original) {
        int before = out.size();
        original.call(level, test, predicate, out, SelectorPrefilter.boxed(limit));
        if (out.size() != before && WRONG.incrementAndGet() <= 20) {
            LOGGER.error("Bons and Furious: vanilla_selector_score_gate says nobody has {}, the original scan selected {}",
                    List.of(gate.objectives), out.get(before));
        }
    }

    private static void announce() {
        announced = true;
        LOGGER.info("Bons and Furious: vanilla_selector_score_gate applies (entity selectors with a scores= that nobody has do not walk the entities){}",
                VERIFY ? " - verify mode" : "");
    }
}
