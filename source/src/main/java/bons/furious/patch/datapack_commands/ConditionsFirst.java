package bons.furious.patch.datapack_commands;

import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import org.slf4j.Logger;

/**
 * vanilla_execute_conditions_first (Minecraft 1.21.1 with NeoForge 21.1.252; server side incl. the integrated server, since 1.1.4), for the lines of data pack functions
 * (BuildContexts.Unbound, one object per line; BuildContextsConditionsMixin keeps the line's plans).
 *
 * <p>What the game does with <code>execute as @e[type=#some:mobs] unless score @s some.id matches 0.. run function ...</code>: for every mob found it first makes a full command
 * source, which includes working out the mob's name twice (as text, and as a chat component with its team colours and hover card). Then it asks the condition, one source after
 * the other, and throws nearly all of them away. Clock functions do that every tick for every mob in the world.
 *
 * <p>With the switch the conditions right after the "as" are asked first, and only entities that pass them get a source. Conditions that can be moved are the ones that only read:
 * <code>if|unless score ...</code>, <code>at @s</code>, and <code>if|unless entity</code> with a selector for the entity itself or for players whose options only read (no
 * <code>predicate=</code>, <code>nbt=</code>, <code>advancements=</code> or random order). The first part that is none of those ends the list.
 *
 * <p>Why the result is the same. BuildContexts.execute works through a line part by part: all sources are made, then the first condition is asked for all of them, then the second,
 * and only then the commands run, one source after the other. Between the "as" and the last movable condition nothing is written, so asking earlier gives the same answers. The
 * sources that remain are made and asked again by the original code, in the same order. A source that fails a condition, or for which a condition throws, leaves no trace there:
 * behind an "as" the parts run forked, runModifier turns an error into "no source" and reports it to nobody. The cost counter counts parts, not sources. The fork limit does count
 * sources, so an "as" that finds as many entities as the limit goes the original way, and so does one that starts from more than one source.
 *
 * <p>If a condition throws for any entity, the whole list goes the original way. When most entities pass, asking twice is no gain: such a line then goes the original way for the
 * next REST runs.
 *
 * <p>Ported to 1.21.1: the game builds a line's parts once and keeps them (ContextChain), so the plan hangs on the line and nothing has to be prepared; the "unknown command" message for a
 * line without a result, and the listeners that heard of errors, are gone with Brigadier's own loop.
 *
 * <p>-Dbons_and_furious.executeConditionsFirst=false switches it off at run time; .metrics=true counts; .verify=true asks every entity the original way too and compares.
 */
public final class ConditionsFirst {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.executeConditionsFirst", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.executeConditionsFirst.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.executeConditionsFirst.metrics");
    public static final AtomicLong PLANS = new AtomicLong(), RUNS = new AtomicLong(), ENTITIES = new AtomicLong(), SPARED = new AtomicLong(), GIVEN_UP = new AtomicLong(), WRONG = new AtomicLong();
    /** Runs that go the original way after one in which at least half of the entities passed. */
    static final int REST = 15;
    /** Selector options that only read. */
    private static final Set<String> READING = Set.of("type", "tag", "team", "name", "scores", "distance", "x", "y", "z", "dx", "dy", "dz", "level", "gamemode", "limit", "sort",
            "x_rotation", "y_rotation");

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_execute_conditions_first: lines with conditions that can go first "
                    + PLANS.get() + ", runs " + RUNS.get() + ", entities asked " + ENTITIES.get() + ", command sources spared " + SPARED.get() + ", runs left to the original " + GIVEN_UP.get()
                    + (VERIFY ? ", different answers " + WRONG.get() : "")), "Bons and Furious conditions first summary"));
        }
    }

    /** A command source that can hand out a copy of itself for another entity without working out that entity's name (for conditions only; none of them reads it). */
    public interface Unnamed {
        CommandSourceStack bons$unnamed(Entity entity);
    }

    private static final int SCORE = 0, AT_SELF = 1, ASK = 2;

    private static final class Stage {
        final int kind;
        final CommandContext<CommandSourceStack> context;
        final RedirectModifier<CommandSourceStack> modifier;
        String objective;               // SCORE: if|unless score @s <objective> matches <range>
        MinMaxBounds.Ints range;
        boolean wanted;                 // SCORE: "if"

        Stage(int kind, CommandContext<CommandSourceStack> context) {
            this.kind = kind;
            this.context = context;
            this.modifier = context.getRedirectModifier();
        }
    }

    /** The plan of the "as" that runs now (server thread; null outside BuildContexts' call of its modifier). */
    private static final ThreadLocal<ConditionsFirst> NOW = new ThreadLocal<>();

    private final CommandContext<CommandSourceStack> behind;    // the part right behind the "as"
    private final Stage[] stages;
    private final Objective[] objectives;   // per run
    private int rest, limit;

    private ConditionsFirst(CommandContext<CommandSourceStack> behind, Stage[] stages) {
        this.behind = behind;
        this.stages = stages;
        this.objectives = new Objective[stages.length];
    }

    // ------------------------------------------------------------------ recognising the parts (once per line)

    /** The names of a part's nodes without a leading "execute", or null when the part does not belong to the execute command. */
    private static String shape(CommandContext<CommandSourceStack> c) {
        List<ParsedCommandNode<CommandSourceStack>> nodes = c.getNodes();
        int from = "execute".equals(c.getRootNode().getName()) ? 0 : 1;
        if (nodes.size() <= from || from == 1 && !"execute".equals(nodes.get(0).getNode().getName())) return null;
        RedirectModifier<CommandSourceStack> modifier = c.getRedirectModifier();
        if (modifier == null || !modifier.getClass().getName().startsWith("net.minecraft.server.commands.ExecuteCommand$$Lambda")) return null;
        StringBuilder names = new StringBuilder();
        for (int i = from; i < nodes.size(); i++) names.append(i == from ? "" : " ").append(nodes.get(i).getNode().getName());
        return names.toString();
    }

    /** "as <targets>": the fork whose entities may be asked first. */
    private static boolean isAsFork(CommandContext<CommandSourceStack> c) {
        return c.isForked() && "as targets".equals(shape(c));
    }

    /** What the line says for one node of a part. */
    private static String text(CommandContext<CommandSourceStack> c, String node) {
        for (ParsedCommandNode<CommandSourceStack> n : c.getNodes()) if (n.getNode().getName().equals(node)) return n.getRange().get(c.getInput());
        return "";
    }

    /** The plan for the parts from this one on; null when the first of them is not a condition that can be moved. */
    private static ConditionsFirst of(CommandContext<CommandSourceStack> first) {
        List<Stage> stages = new ArrayList<>(3);
        boolean asks = false;
        for (CommandContext<CommandSourceStack> c = first; c != null && c.getChild() != null; c = c.getChild()) {
            Stage s = stage(c);
            if (s == null) break;
            stages.add(s);
            asks |= s.kind != AT_SELF;
        }
        while (!stages.isEmpty() && stages.get(stages.size() - 1).kind == AT_SELF) stages.remove(stages.size() - 1);
        if (!asks) return null;
        if (METRICS) PLANS.incrementAndGet();
        return new ConditionsFirst(first, stages.toArray(new Stage[0]));
    }

    private static Stage stage(CommandContext<CommandSourceStack> c) {
        String shape = shape(c);
        if (shape == null || !c.isForked()) return null;
        if (shape.equals("at targets")) return text(c, "targets").equals("@s") ? new Stage(AT_SELF, c) : null;
        boolean wanted = shape.startsWith("if ");
        if (!wanted && !shape.startsWith("unless ")) return null;
        String rest = shape.substring(wanted ? 3 : 7);
        if (rest.equals("entity entities")) return onlyReads(text(c, "entities")) ? new Stage(ASK, c) : null;
        if (!rest.startsWith("score target targetObjective ")) return null;
        String what = rest.substring("score target targetObjective ".length()), target = text(c, "target");
        if (what.equals("matches range")) {
            if (target.equals("@s")) {
                Stage s = new Stage(SCORE, c);
                s.objective = c.getArgument("targetObjective", String.class);
                s.range = c.getArgument("range", MinMaxBounds.Ints.class);
                s.wanted = wanted;
                return s;
            }
            return oneHolder(target) ? new Stage(ASK, c) : null;
        }
        return what.endsWith(" source sourceObjective") && oneHolder(target) && oneHolder(text(c, "source")) ? new Stage(ASK, c) : null;
    }

    private static boolean oneHolder(String holder) {
        return !holder.isEmpty() && !holder.equals("*") && (holder.charAt(0) != '@' || onlyReads(holder));
    }

    /** @s, @a or @p, without options or with options that only read. */
    static boolean onlyReads(String selector) {
        int n = selector.length();
        if (n < 2 || selector.charAt(0) != '@' || "sap".indexOf(selector.charAt(1)) < 0) return false;
        if (n == 2) return true;
        if (selector.charAt(2) != '[' || selector.charAt(n - 1) != ']') return false;
        int i = 3, end = n - 1;
        while (i < end) {
            int eq = selector.indexOf('=', i);
            if (eq < 0 || eq >= end) return selector.substring(i, end).isBlank();
            String option = selector.substring(i, eq).trim();
            if (!READING.contains(option)) return false;
            int depth = 0, from = eq + 1;
            char quote = 0;
            for (i = from; i < end; i++) {
                char ch = selector.charAt(i);
                if (quote != 0) {
                    if (ch == '\\') i++;
                    else if (ch == quote) quote = 0;
                } else if (ch == '"' || ch == '\'') quote = ch;
                else if (ch == '{' || ch == '[') depth++;
                else if (ch == '}' || ch == ']') depth--;
                else if (ch == ',' && depth == 0) break;
            }
            if (quote != 0 || depth != 0) return false;
            if (option.equals("sort") && selector.substring(from, Math.min(i, end)).trim().equals("random")) return false;
            i++;
        }
        return true;
    }

    // ------------------------------------------------------------------ the "as" fork

    private static final class Alone {
        static final boolean YES = Neighbours.clear("vanilla_execute_conditions_first", net.minecraft.server.commands.ExecuteCommand.class, CommandSourceStack.class,
                net.minecraft.commands.execution.tasks.BuildContexts.class);
    }

    /** The plans of a function line, one for each "as" with conditions that can go first behind it; null when it has none. */
    @SuppressWarnings("unchecked")
    public static ConditionsFirst[] plans(CommandContext<?> first) {
        List<ConditionsFirst> plans = null;
        for (CommandContext<CommandSourceStack> c = (CommandContext<CommandSourceStack>) first; c != null && c.getChild() != null; c = c.getChild()) {
            ConditionsFirst plan = isAsFork(c) ? of(c.getChild()) : null;
            if (plan == null) continue;
            if (!Alone.YES) return null;    // somebody unread changes what this relies on
            if (plans == null) plans = new ArrayList<>(2);
            plans.add(plan);
        }
        return plans == null ? null : plans.toArray(new ConditionsFirst[0]);
    }

    /** BuildContexts.execute runs the modifier of one of the line's parts for one source. */
    public static <R> R run(ConditionsFirst[] plans, CommandContext<?> context, int sources, int forkLimit, Supplier<R> original) {
        if (!enabled || sources != 1) return original.get();
        Object behind = context.getChild();
        for (ConditionsFirst plan : plans) {
            if (plan.behind != behind) continue;
            plan.limit = forkLimit;
            NOW.set(plan);
            try {
                return original.get();
            } finally {
                NOW.remove();
            }
        }
        return original.get();
    }

    /** ExecuteCommand's "as" fork (lambda$register$6): the entities its selector found, without those that the conditions right behind it turn away. */
    public static Collection<? extends Entity> select(CommandContext<CommandSourceStack> context, Collection<? extends Entity> found) {
        if (found.size() < 2) return found;
        ConditionsFirst plan = NOW.get();
        return plan == null || plan.behind != context.getChild() || found.size() >= plan.limit ? found : plan.remaining(context.getSource(), found);
    }

    private Collection<? extends Entity> remaining(CommandSourceStack source, Collection<? extends Entity> found) {
        if (this.rest > 0) {
            this.rest--;
            return found;
        }
        if (!source.hasPermission(2)) return found;     // a source that may not use selectors gets the original error
        Scoreboard board = source.getServer().getScoreboard();
        List<Entity> remaining = new ArrayList<>(Math.min(found.size(), 16));
        try {
            for (int i = 0; i < this.stages.length; i++) {
                if (this.stages[i].kind == SCORE && (this.objectives[i] = board.getObjective(this.stages[i].objective)) == null) return found;     // the original error, for each source
            }
            if (METRICS) RUNS.incrementAndGet();
            for (Entity e : found) {
                boolean passes = passes(source, e, board);
                if (VERIFY && passes != original(source, e)) {
                    if (WRONG.incrementAndGet() <= 20) LOGGER.error("Bons and Furious: vanilla_execute_conditions_first says {} for {}, the original does not: {}", passes, e, this.stages[0].context.getInput());
                    return found;
                }
                if (passes) remaining.add(e);
            }
        } catch (CommandSyntaxException | RuntimeException e) {
            if (METRICS) GIVEN_UP.incrementAndGet();
            return found;
        } finally {
            for (int i = 0; i < this.objectives.length; i++) this.objectives[i] = null;
        }
        if (remaining.size() * 2 >= found.size()) this.rest = REST;
        if (METRICS) {
            ENTITIES.addAndGet(found.size());
            SPARED.addAndGet(found.size() - remaining.size());
        }
        return remaining.size() == found.size() ? found : remaining;
    }

    private boolean passes(CommandSourceStack source, Entity entity, Scoreboard board) throws CommandSyntaxException {
        CommandSourceStack s = null;
        for (int i = 0; i < this.stages.length; i++) {
            Stage stage = this.stages[i];
            if (stage.kind == SCORE) {
                // ExecuteCommand.checkScore with the entity that @s stands for
                ReadOnlyScoreInfo score = board.getPlayerScoreInfo(entity, this.objectives[i]);
                boolean matches = score != null && stage.range.matches(score.value());
                if (matches != stage.wanted) return false;
                continue;
            }
            if (s == null) s = ((Unnamed) (Object) source).bons$unnamed(entity);
            if (stage.kind == AT_SELF) {
                s = s.withLevel((ServerLevel) entity.level()).withPosition(entity.position()).withRotation(entity.getRotationVector());
                continue;
            }
            Collection<CommandSourceStack> next = stage.modifier.apply(stage.context.copyFor(s));
            if (next.isEmpty()) return false;
            if (next.size() != 1) throw new IllegalStateException("a condition made " + next.size() + " sources");
            s = next.iterator().next();
        }
        return true;
    }

    /** Verify mode: the full source and every part's own code, as the game runs them. */
    private boolean original(CommandSourceStack source, Entity entity) throws CommandSyntaxException {
        CommandSourceStack s = source.withEntity(entity);
        for (Stage stage : this.stages) {
            Collection<CommandSourceStack> next = stage.modifier.apply(stage.context.copyFor(s));
            if (next.isEmpty()) return false;
            s = next.iterator().next();
        }
        return true;
    }
}