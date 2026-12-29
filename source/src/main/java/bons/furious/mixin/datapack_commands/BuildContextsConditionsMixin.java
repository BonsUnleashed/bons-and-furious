package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.ConditionsFirst;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.ResultConsumer;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ContextChain;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.commands.execution.tasks.BuildContexts;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_execute_conditions_first (server side incl. the integrated server): BuildContexts.execute works through the parts of a command line and calls ContextChain.runModifier for
 * each source of each part. A function's line is one BuildContexts.Unbound for as long as the data packs are loaded; its second run looks whether an "as" in it has conditions behind
 * it that can go first. In such a line the call for that "as" runs with the plan at hand (ConditionsFirst.run; ExecuteAsConditionsMixin asks it). Same call, same result object. All
 * other lines, and commands that are not from a function, keep the original call. No Minecraft code is carried.
 */
@Mixin(value = BuildContexts.class, remap = false)
public abstract class BuildContextsConditionsMixin {
    @Shadow
    @Final
    private ContextChain<?> command;
    @Unique
    private ConditionsFirst[] bons$plans;
    @Unique
    private byte bons$runs;
    /** How many sources the part that runs now started from. */
    @Unique
    private int bons$sources;

    @Inject(method = "execute(Lnet/minecraft/commands/ExecutionCommandSource;Ljava/util/List;Lnet/minecraft/commands/execution/ExecutionContext;Lnet/minecraft/commands/execution/Frame;Lnet/minecraft/commands/execution/ChainModifiers;)V",
            require = 0, at = @At("HEAD"))
    private void bons$lookForConditions(CallbackInfo ci) {
        if (this.bons$runs < 2 && ConditionsFirst.enabled && (Object) this instanceof BuildContexts.Unbound && ++this.bons$runs == 2) {
            this.bons$plans = ConditionsFirst.plans(this.command.getTopContext());
        }
    }

    /** The first of the method's two loops over sources: one part, all its sources. */
    @WrapOperation(method = "execute(Lnet/minecraft/commands/ExecutionCommandSource;Ljava/util/List;Lnet/minecraft/commands/execution/ExecutionContext;Lnet/minecraft/commands/execution/Frame;Lnet/minecraft/commands/execution/ChainModifiers;)V",
            require = 0, at = @At(value = "INVOKE", ordinal = 0, target = "Ljava/util/List;iterator()Ljava/util/Iterator;"))
    private Iterator<?> bons$countSources(List<?> sources, Operation<Iterator<?>> original) {
        this.bons$sources = sources.size();
        return original.call(sources);
    }

    @WrapOperation(method = "execute(Lnet/minecraft/commands/ExecutionCommandSource;Ljava/util/List;Lnet/minecraft/commands/execution/ExecutionContext;Lnet/minecraft/commands/execution/Frame;Lnet/minecraft/commands/execution/ChainModifiers;)V",
            require = 0, at = @At(value = "INVOKE",
            target = "Lcom/mojang/brigadier/context/ContextChain;runModifier(Lcom/mojang/brigadier/context/CommandContext;Ljava/lang/Object;Lcom/mojang/brigadier/ResultConsumer;Z)Ljava/util/Collection;"))
    private Collection<?> bons$withPlan(CommandContext<?> context, Object source, ResultConsumer<?> consumer, boolean forked, Operation<Collection<?>> original,
                                        @Local(argsOnly = true) ExecutionContext<?> execution) {
        ConditionsFirst[] plans = this.bons$plans;
        if (plans == null) return original.call(context, source, consumer, forked);
        return ConditionsFirst.run(plans, context, this.bons$sources, execution.forkLimit(), () -> original.call(context, source, consumer, forked));
    }
}
