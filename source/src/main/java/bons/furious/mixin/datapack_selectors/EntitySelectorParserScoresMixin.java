package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.ScoreGate;
import bons.furious.patch.datapack_selectors.ScoreParserState;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * vanilla_selector_score_gate (Minecraft 1.21.1 with NeoForge 21.1.252, both sides; acts where selectors are parsed): right
 * after parseSelector's only write to the predicate list (the "@e"/"@n" branch adds Entity::isAlive) the list is remembered
 * when it is exactly that one object. The type and tag handlers extend that run when the list was still exactly the run before
 * their addPredicate call and is the run plus their predicate after it. The scores option's map becomes a gate when the list is
 * exactly the run at that moment; getSelector hands the gate to the new selector when the list still starts with that run and
 * the scores predicate, and no single entity type is set (ScoreGate.attach). Parse-time only; the parser's own fields and its
 * result are unchanged.
 *
 * Ported to 1.21.1: a list of predicates, compared element by element by identity, instead of one chained predicate field.
 */
@Mixin(value = EntitySelectorParser.class, remap = false)
public abstract class EntitySelectorParserScoresMixin implements ScoreParserState {
    @Shadow
    @Final
    private List<Predicate<Entity>> predicates;
    @Shadow
    private EntityType<?> type;
    /** The list's elements while only type= and tag= options have added to it; null before the base. */
    @Unique
    private Object[] bons$typeTagRun;
    @Unique
    private Map<String, MinMaxBounds.Ints> bons$scores;
    @Unique
    private ScoreGate bons$gate;
    /** The run and the scores predicate behind it, as they stood when the gate was made. */
    @Unique
    private Object[] bons$gateRun;

    @Inject(method = "parseSelector", require = 0, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
    private void bons$scoresBase(CallbackInfo ci) {
        this.bons$typeTagRun = this.predicates.size() == 1 ? new Object[] {this.predicates.get(0)} : null;
    }

    @ModifyReturnValue(method = "getSelector", require = 0, at = @At("RETURN"))
    private EntitySelector bons$attachScoreGate(EntitySelector selector) {
        return this.bons$gate != null && this.bons$listStartsWith(this.bons$gateRun) ? ScoreGate.attach(selector, this.bons$gate, this.type) : selector;
    }

    @Unique
    private boolean bons$listStartsWith(Object[] run) {
        List<Predicate<Entity>> list = this.predicates;
        if (list.size() < run.length) return false;
        for (int i = 0; i < run.length; i++) {
            if (list.get(i) != run[i]) return false;
        }
        return true;
    }

    @Unique
    private static Object[] bons$and(Object[] run, Object next) {
        Object[] grown = Arrays.copyOf(run, run.length + 1);
        grown[run.length] = next;
        return grown;
    }

    @Override
    public boolean bons$onlyTypeAndTag() {
        Object[] run = this.bons$typeTagRun;
        return run != null && this.predicates.size() == run.length && this.bons$listStartsWith(run);
    }

    @Override
    public void bons$typeOrTagAdded(Predicate<?> predicate) {
        Object[] grown = bons$and(this.bons$typeTagRun, predicate);
        this.bons$typeTagRun = this.predicates.size() == grown.length && this.bons$listStartsWith(grown) ? grown : null;
    }

    @Override
    public void bons$noteScores(Map<String, MinMaxBounds.Ints> scores) {
        this.bons$scores = scores;
    }

    @Override
    public void bons$offerScores(Predicate<?> predicate) {
        if (this.bons$gate == null && this.bons$onlyTypeAndTag()) {
            this.bons$gate = ScoreGate.of(this.bons$scores);
            this.bons$gateRun = bons$and(this.bons$typeTagRun, predicate);
        }
        this.bons$scores = null;
    }
}
