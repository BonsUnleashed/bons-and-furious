package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreGate;
import bons.furious.patch.datapack_selectors.ScoreParserState;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1 on Forge 47.4.28, 47.4.16 too, both sides; acts where selectors are parsed):
 * after parseSelector (m_121281_) writes "@e"'s base predicate (Entity::isAlive, its only write of the predicate field) that
 * object is remembered; the type and tag handlers move it on when the field still held it before their addPredicate call. Any
 * other write of the field ends the type and tag prefix. The scores option's map becomes a gate when the field holds the
 * remembered object at that moment, and getSelector (m_121230_) hands the gate to the new selector when no single entity type is
 * set (ScoreGate.attach). Parse-time only; the parser's own fields and its result are unchanged.
 */
@Mixin(value = EntitySelectorParser.class, remap = false)
public abstract class EntitySelectorParserScoresMixin implements ScoreParserState {
    @Shadow
    private Predicate<Entity> f_121170_;
    @Shadow
    private EntityType<?> f_121185_;
    @Unique
    private Predicate<Entity> bons$typeTagChain;
    @Unique
    private Map<String, MinMaxBounds.Ints> bons$scores;
    @Unique
    private ScoreGate bons$gate;

    @Inject(method = "m_121281_", require = 0, at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
            target = "Lnet/minecraft/commands/arguments/selector/EntitySelectorParser;f_121170_:Ljava/util/function/Predicate;"))
    private void bons$scoresBase(CallbackInfo ci) {
        this.bons$typeTagChain = this.f_121170_;
    }

    @ModifyReturnValue(method = "m_121230_", require = 0, at = @At("RETURN"))
    private EntitySelector bons$attachScoreGate(EntitySelector selector) {
        return ScoreGate.attach(selector, this.bons$gate, this.f_121185_);
    }

    @Override
    public boolean bons$onlyTypeAndTag() {
        return this.bons$typeTagChain != null && this.f_121170_ == this.bons$typeTagChain;
    }

    @Override
    public void bons$typeOrTagAdded() {
        this.bons$typeTagChain = this.f_121170_;
    }

    @Override
    public void bons$noteScores(Map<String, MinMaxBounds.Ints> scores) {
        this.bons$scores = scores;
    }

    @Override
    public void bons$offerScores() {
        if (this.bons$gate == null && this.bons$onlyTypeAndTag()) this.bons$gate = ScoreGate.of(this.bons$scores);
        this.bons$scores = null;
    }
}
