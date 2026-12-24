package bons.furious.patch.datapack_commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.tree.CommandNode;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;

/**
 * vanilla_execute_conditions_first (since 1.1.4): in a prepared command, the part right after an "as" fork. It is an ordinary command context (every field as Brigadier would have
 * built it) that also carries the conditions that follow the fork.
 */
public final class PlannedContext extends CommandContext<CommandSourceStack> {
    final ConditionsFirst plan;

    PlannedContext(CommandSourceStack source, String input, Map<String, ParsedArgument<CommandSourceStack, ?>> arguments, Command<CommandSourceStack> command,
                   CommandNode<CommandSourceStack> rootNode, List<ParsedCommandNode<CommandSourceStack>> nodes, StringRange range, CommandContext<CommandSourceStack> child,
                   RedirectModifier<CommandSourceStack> modifier, boolean forks, ConditionsFirst plan) {
        super(source, input, arguments, command, rootNode, nodes, range, child, modifier, forks);
        this.plan = plan;
    }
}