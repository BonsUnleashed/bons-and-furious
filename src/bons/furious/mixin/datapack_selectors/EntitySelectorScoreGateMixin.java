package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.GatedSelector;
import bons.furious.patch.datapack_selectors.ScoreGate;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1 on Forge 47.4.28, 47.4.16 too; server side incl. the integrated server): the
 * selector's gate (set by EntitySelectorParserScoresMixin at parse time, null for most) and addEntities' (m_121154_) whole-level
 * ServerLevel.getEntities call (m_261178_), which ScoreGate.scan answers. Priority 400 makes this the innermost wrapper of that
 * call, inside vanilla_selector_tag_index's (500) and the others' (1000), so its answer replaces whatever type test they made.
 * findEntitiesRaw (m_245733_, addEntities' only caller) opens an answer at its start and closes it at its end, so the scoreboard is
 * asked once per call and not once per dimension; its argument and its result pass through unchanged. The position-box call
 * (m_260826_) is not touched. require = 0: degrades to vanilla. No Minecraft code.
 */
@Mixin(value = EntitySelector.class, priority = 400, remap = false)
public abstract class EntitySelectorScoreGateMixin implements GatedSelector {
    @Unique
    private ScoreGate bons$scoreGate;
    @Unique
    private byte bons$scoreAnswer;

    @Override
    public void bons$setScoreGate(ScoreGate gate) {
        this.bons$scoreGate = gate;
    }

    @Override
    public ScoreGate bons$scoreGate() {
        return this.bons$scoreGate;
    }

    @Override
    public byte bons$scoreAnswer() {
        return this.bons$scoreAnswer;
    }

    @Override
    public void bons$setScoreAnswer(byte answer) {
        this.bons$scoreAnswer = answer;
    }

    @ModifyVariable(method = "m_245733_", require = 0, at = @At("HEAD"), argsOnly = true)
    private CommandSourceStack bons$openScoreAnswer(CommandSourceStack source) {
        this.bons$scoreAnswer = ScoreGate.OPEN;
        return source;
    }

    @ModifyReturnValue(method = "m_245733_", require = 0, at = @At("RETURN"))
    private List<? extends Entity> bons$closeScoreAnswer(List<? extends Entity> found) {
        this.bons$scoreAnswer = ScoreGate.CLOSED;
        return found;
    }

    @WrapOperation(method = "m_121154_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;m_261178_(Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I)V"))
    private void bons$scoreGateScan(ServerLevel level, EntityTypeTest<?, ?> test, Predicate<?> predicate, List<?> out, int limit,
                                    Operation<Void> original) {
        ScoreGate.scan(this, level, test, predicate, out, limit, original);
    }
}
