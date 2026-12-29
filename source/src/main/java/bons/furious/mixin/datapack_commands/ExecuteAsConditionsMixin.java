package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.ConditionsFirst;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.context.CommandContext;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.ExecuteCommand;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_execute_conditions_first (server side incl. the integrated server): "execute as" (lambda$register$6) asks its selector for the entities (EntityArgument.getOptionalEntities)
 * and makes a command source for each. In a function line with a plan the entities that the conditions right behind it turn away are taken out of that list first (ConditionsFirst).
 * No Minecraft code is carried.
 */
@Mixin(value = ExecuteCommand.class, remap = false)
public abstract class ExecuteAsConditionsMixin {
    @ModifyExpressionValue(method = "lambda$register$6", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/arguments/EntityArgument;getOptionalEntities(Lcom/mojang/brigadier/context/CommandContext;Ljava/lang/String;)Ljava/util/Collection;"))
    private static Collection<? extends Entity> bons$conditionsFirst(Collection<? extends Entity> found, @Local(argsOnly = true) CommandContext<CommandSourceStack> context) {
        return ConditionsFirst.select(context, found);
    }
}