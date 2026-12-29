package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.Trace;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * vanilla_climate_search_trace (Minecraft 1.21.1 world generation).
 *
 * Climate.RTree.search asks Trace first: a search that belongs to a look is answered there and changes nothing, a search of a thread that left look-ups out settles them, and
 * every other search runs as always. Priority 500, so that this question comes before the one of vanilla_climate_search_repeat (1000): a remembered search must not be
 * noted for a search that never runs. Two fields are added to a tree: what never changes about it, and the look-ups threads left out. Climate.RTree and its DistanceMetric
 * are not public, hence the string target and the coerced parameter. Ported to 1.21.1: the search is the same code.
 */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree", priority = 500, remap = false)
public abstract class ClimateTreeTraceMixin implements Trace.Tree {
    @Shadow @Final private ThreadLocal<?> lastResult;
    @Unique
    private transient volatile Trace.Facts bons$facts;
    @Unique
    private transient volatile ConcurrentHashMap<Thread, Trace.Owed> bons$owed;

    @SuppressWarnings("unchecked")
    @Override
    public ThreadLocal<Object> bons$last() {
        return (ThreadLocal<Object>) this.lastResult;
    }

    @Override
    public Trace.Facts bons$facts() {
        return this.bons$facts;
    }

    @Override
    public void bons$facts(Trace.Facts facts) {
        this.bons$facts = facts;
    }

    @Override
    public ConcurrentHashMap<Thread, Trace.Owed> bons$owed() {
        return this.bons$owed;
    }

    @Override
    public void bons$owed(ConcurrentHashMap<Thread, Trace.Owed> owed) {
        this.bons$owed = owed;
    }

    @Inject(method = "search", at = @At("HEAD"), cancellable = true)
    private void bons$followed(Climate.TargetPoint target, @Coerce Object metric, CallbackInfoReturnable<Object> cir) {
        Object value = Trace.search(this, target, metric);
        if (value != Trace.NONE) cir.setReturnValue(value);
    }
}
