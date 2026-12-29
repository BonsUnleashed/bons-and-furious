package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreParserState;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.HashMap;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.commands.arguments.selector.options.EntitySelectorOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_selector_score_gate (Minecraft 1.21.1 with NeoForge 21.1.252, both sides; acts where selectors are parsed): the scores option handler
 * (EntitySelectorOptions lambda$bootStrap$53, whose predicate is lambda$bootStrap$52) makes one map from Maps.newHashMap(), fills it and hands it to
 * its predicate. The map is noted on the parser when it is made (returned unchanged) and offered right before the handler's
 * addPredicate call, when it is complete. After each addPredicate call of the type (lambda$bootStrap$44) and tag (lambda$bootStrap$47) handlers the
 * parser is told which predicate was added, so it can follow the run of type and tag predicates. The predicate objects and the calls are
 * vanilla's, unchanged. require = 0: degrades to vanilla. No Minecraft code.
 */
@Mixin(value = EntitySelectorOptions.class, remap = false)
public abstract class EntitySelectorScoresOptionMixin {
    @ModifyExpressionValue(method = "lambda$bootStrap$53", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/Maps;newHashMap()Ljava/util/HashMap;"))
    private static HashMap<String, MinMaxBounds.Ints> bons$noteScores(HashMap<String, MinMaxBounds.Ints> scores,
                                                                      @Local(argsOnly = true) EntitySelectorParser parser) {
        if ((Object) parser instanceof ScoreParserState state) state.bons$noteScores(scores);
        return scores;
    }

    @WrapOperation(method = "lambda$bootStrap$53", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/arguments/selector/EntitySelectorParser;addPredicate(Ljava/util/function/Predicate;)V"))
    private static void bons$offerScores(EntitySelectorParser parser, Predicate<Entity> predicate, Operation<Void> original) {
        if ((Object) parser instanceof ScoreParserState state) state.bons$offerScores(predicate);
        original.call(parser, predicate);
    }

    @WrapOperation(method = {"lambda$bootStrap$44", "lambda$bootStrap$47"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/arguments/selector/EntitySelectorParser;addPredicate(Ljava/util/function/Predicate;)V"))
    private static void bons$typeOrTagAdded(EntitySelectorParser parser, Predicate<Entity> predicate, Operation<Void> original) {
        ScoreParserState state = (Object) parser instanceof ScoreParserState s && s.bons$onlyTypeAndTag() ? s : null;
        original.call(parser, predicate);
        if (state != null) state.bons$typeOrTagAdded(predicate);
    }
}
