package bons.furious.patch.datapack_commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.context.SuggestionContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.UnaryOperator;
import net.minecraft.commands.CommandSourceStack;
import org.slf4j.Logger;

/**
 * Part of vanilla_execute_conditions_first (Minecraft 1.20.1 on Forge 47.4.28, Brigadier 1.1.8; server side incl. the integrated server, since 1.1.4): a function's line in which
 * conditions that can be asked first follow an "execute as".
 *
 * <p>A function's line is parsed once, when data packs load. Each time it runs (CommandFunction$CommandEntry.execute, m_164875_), Brigadier builds a context for every part of the
 * line again: "execute", "as", each condition, "run", the command itself. Only the first of them differs from run to run, by who runs it; the others are the same objects' contents
 * every time and are copied for each source on the way anyway. This builder keeps the parts after the first, with the plan (ConditionsFirst) in the part behind each "as", and makes
 * only the first one new. Lines without such a plan are left alone.
 *
 * <p>Why the result is the same: Brigadier's contexts cannot be changed after they are made, and the builders behind them are not touched after the parse (a parse result belongs to
 * its function entry alone; the only write is the source of the first part, which is written here too). Field by field the contexts are what build() makes; that is compared once per
 * line, and in every run with -Dbons_and_furious.executeConditionsFirst.verify=true.
 *
 * <p>The builder is made when a line runs for the second time, so lines that run once cost nothing extra.
 */
public final class PreparedCommand extends CommandContextBuilder<CommandSourceStack> {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final AtomicLong PREPARED = new AtomicLong(), RUNS = new AtomicLong(), WRONG = new AtomicLong();
    private final CommandContextBuilder<CommandSourceStack> parsed;
    private final ParseResults<CommandSourceStack> results;
    private final String input;
    private final CommandContext<CommandSourceStack> child;
    private final RedirectModifier<CommandSourceStack> modifier;
    private final boolean forks;

    private PreparedCommand(ParseResults<CommandSourceStack> parse, CommandContext<CommandSourceStack> built, CommandContext<CommandSourceStack> child) {
        super(parse.getContext().getDispatcher(), parse.getContext().getSource(), parse.getContext().getRootNode(), parse.getContext().getRange().getStart());
        this.parsed = parse.getContext();
        this.input = parse.getReader().getString();
        this.modifier = built.getRedirectModifier();
        this.forks = built.isForked();
        this.child = child;
        this.results = new ParseResults<>(this, parse.getReader(), parse.getExceptions());
    }

    /** Null when the line has no conditions that can go first, or cannot be prepared (it then runs the original way). */
    public static PreparedCommand of(ParseResults<CommandSourceStack> parse) {
        CommandContextBuilder<CommandSourceStack> parsed = parse.getContext();
        if (parsed.getChild() == null || parsed.getClass() != CommandContextBuilder.class || parse.getReader().canRead() || !ConditionsFirst.alone()) return null;
        String input = parse.getReader().getString();
        try {
            CommandContext<CommandSourceStack> built = parsed.build(input);
            if (built.getChild() == null) return null;
            CommandContext<CommandSourceStack> child = chain(parsed.getChild(), built.getChild(), ConditionsFirst.isAsFork(built), input);
            if (child == built.getChild()) return null;     // no part has a plan
            PreparedCommand p = new PreparedCommand(parse, built, child);
            // once per line: field by field what Brigadier builds itself (another Brigadier version could put more into a context)
            CommandContext<CommandSourceStack> want = parsed.build(input), made = p.first(input);
            String wrong = want.getClass() != CommandContext.class ? "context class " + want.getClass().getName() : difference(want, made);
            if (wrong != null) {
                LOGGER.warn("Bons and Furious: vanilla_execute_conditions_first leaves this line alone, {} would differ: {}", wrong, input);
                return null;
            }
            if (ConditionsFirst.METRICS) PREPARED.incrementAndGet();
            return p;
        } catch (RuntimeException e) {
            LOGGER.warn("Bons and Furious: vanilla_execute_conditions_first leaves this line alone: {}", input, e);
            return null;
        }
    }

    /** The parts from this one on, as built (the same objects where nothing is planned), except that a part right after an "as" fork also gets its plan. */
    private static CommandContext<CommandSourceStack> chain(CommandContextBuilder<CommandSourceStack> b, CommandContext<CommandSourceStack> c, boolean afterAs, String input) {
        CommandContext<CommandSourceStack> child = c.getChild() == null ? null : chain(b.getChild(), c.getChild(), ConditionsFirst.isAsFork(c), input);
        ConditionsFirst plan = afterAs ? ConditionsFirst.of(c) : null;
        if (plan != null) {
            return new PlannedContext(b.getSource(), input, b.getArguments(), b.getCommand(), b.getRootNode(), b.getNodes(), b.getRange(), child, c.getRedirectModifier(), c.isForked(), plan);
        }
        if (child == c.getChild()) return c;
        return new CommandContext<>(b.getSource(), input, b.getArguments(), b.getCommand(), b.getRootNode(), b.getNodes(), b.getRange(), child, c.getRedirectModifier(), c.isForked());
    }

    /** What Commands.mapSource (m_242611_) returns for this line, with this builder as its context. */
    public ParseResults<CommandSourceStack> with(UnaryOperator<CommandSourceStack> source) {
        CommandSourceStack now = source.apply(this.parsed.getSource());
        this.parsed.withSource(now);     // the game leaves the last run's source there; an older one would be kept until the next /reload
        withSource(now);
        return this.results;
    }

    @Override
    public CommandContext<CommandSourceStack> build(String input) {
        if (input != this.input) return this.parsed.withSource(getSource()).build(input);
        CommandContext<CommandSourceStack> made = first(input);
        if (ConditionsFirst.METRICS) {
            RUNS.incrementAndGet();
            if (ConditionsFirst.VERIFY) return verified(made, input);
        }
        return made;
    }

    private CommandContext<CommandSourceStack> first(String input) {
        CommandContextBuilder<CommandSourceStack> b = this.parsed;
        return new CommandContext<>(getSource(), input, b.getArguments(), b.getCommand(), b.getRootNode(), b.getNodes(), b.getRange(), this.child, this.modifier, this.forks);
    }

    private CommandContext<CommandSourceStack> verified(CommandContext<CommandSourceStack> made, String input) {
        CommandSourceStack before = this.parsed.getSource();
        CommandContext<CommandSourceStack> want = this.parsed.withSource(getSource()).build(input);
        this.parsed.withSource(before);
        String wrong = difference(want, made);
        if (wrong == null) return made;
        if (WRONG.incrementAndGet() <= 20) LOGGER.error("Bons and Furious: vanilla_execute_conditions_first: {} of the line's context differs in: {}", wrong, input);
        return want;
    }

    /** The first field in which two chains of contexts differ (null: none). Arguments are compared by asking for each argument node's value. */
    public static String difference(CommandContext<CommandSourceStack> want, CommandContext<CommandSourceStack> made) {
        int part = 0;
        CommandContext<CommandSourceStack> a = want, b = made;
        for (; a != null && b != null; a = a.getChild(), b = b.getChild(), part++) {
            String at = "part " + part + " ";
            if (a.getSource() != b.getSource()) return at + "source";
            if (a.getInput() != b.getInput()) return at + "input";
            if (a.getCommand() != b.getCommand()) return at + "command";
            if (a.getRootNode() != b.getRootNode()) return at + "root node";
            if (a.getNodes() != b.getNodes()) return at + "nodes";
            if (!a.getRange().equals(b.getRange())) return at + "range";
            if (a.getRedirectModifier() != b.getRedirectModifier()) return at + "redirect modifier";
            if (a.isForked() != b.isForked()) return at + "fork flag";
            for (ParsedCommandNode<CommandSourceStack> n : a.getNodes()) {
                if (n.getNode() instanceof com.mojang.brigadier.tree.ArgumentCommandNode<?, ?>
                        && a.getArgument(n.getNode().getName(), Object.class) != b.getArgument(n.getNode().getName(), Object.class)) return at + "argument " + n.getNode().getName();
            }
        }
        return a != null || b != null ? "number of parts" : null;
    }

    // ---- what the original builder would say about the first part, for anyone who looks at the parse result

    @Override
    public Map<String, ParsedArgument<CommandSourceStack, ?>> getArguments() {
        return this.parsed.getArguments();
    }

    @Override
    public CommandNode<CommandSourceStack> getRootNode() {
        return this.parsed == null ? super.getRootNode() : this.parsed.getRootNode();
    }

    @Override
    public Command<CommandSourceStack> getCommand() {
        return this.parsed.getCommand();
    }

    @Override
    public List<ParsedCommandNode<CommandSourceStack>> getNodes() {
        return this.parsed.getNodes();
    }

    @Override
    public CommandContextBuilder<CommandSourceStack> getChild() {
        return this.parsed.getChild();
    }

    @Override
    public StringRange getRange() {
        return this.parsed.getRange();
    }

    @Override
    public CommandContextBuilder<CommandSourceStack> copy() {
        return this.parsed.copy().withSource(getSource());
    }

    @Override
    public SuggestionContext<CommandSourceStack> findSuggestionContext(int cursor) {
        return this.parsed.findSuggestionContext(cursor);
    }
}