package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.ConditionsFirst;
import bons.furious.patch.datapack_commands.PreparedCommand;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.ParseResults;
import java.util.function.UnaryOperator;
import net.minecraft.commands.CommandFunction;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_execute_conditions_first (server side incl. the integrated server): a function line's execute (m_164875_) puts the source into its parse result (Commands.mapSource,
 * m_242611_) and hands that to Brigadier. The second run looks whether the line has conditions that can go first; from the third on such a line hands over a prepared parse result
 * that carries them (PreparedCommand). All other lines keep the original call. No Minecraft code is carried.
 */
@Mixin(value = CommandFunction.CommandEntry.class, remap = false)
public abstract class CommandEntryPreparedMixin {
    @Unique
    private PreparedCommand bons$prepared;
    @Unique
    private byte bons$runs;

    @WrapOperation(method = "m_164875_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/Commands;m_242611_(Lcom/mojang/brigadier/ParseResults;Ljava/util/function/UnaryOperator;)Lcom/mojang/brigadier/ParseResults;"))
    private ParseResults<CommandSourceStack> bons$prepare(ParseResults<CommandSourceStack> parse, UnaryOperator<CommandSourceStack> source,
                                                          Operation<ParseResults<CommandSourceStack>> original) {
        PreparedCommand prepared = this.bons$prepared;
        if (prepared != null && ConditionsFirst.enabled) return prepared.with(source);
        if (this.bons$runs < 2 && ConditionsFirst.enabled && ++this.bons$runs == 2) this.bons$prepared = PreparedCommand.of(parse);
        return original.call(parse, source);
    }
}