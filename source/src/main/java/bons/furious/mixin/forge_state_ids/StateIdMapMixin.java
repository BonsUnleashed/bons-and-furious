package bons.furious.mixin.forge_state_ids;

import bons.furious.patch.forge_state_ids.StateIdBake;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.IdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * forge_snapshot_same_state_ids.
 *
 * <p>The table that numbers every block state of the game (Block.BLOCK_STATE_REGISTRY). When a client joins a NeoForge server and when
 * it leaves a server or a world, NeoForge applies a registry snapshot (RegistryManager.applySnapshot): it clears this table and, once
 * the block registry is in place, adds every state of every block again in block number order. The numbers are only different when a
 * block's number is.
 *
 * <p>clear(): the content is set aside instead of being wiped, and the table is empty from that moment, as it was. The bake's first
 * add() takes the content back when it adds the state that had number 0; from there each add() only checks that the state it
 * adds is the one that already has that number. At the first difference the table is cleared for real, filled with the states checked so
 * far, and filled on as before; when the bake ends early it is cut the same way. So after the bake the table holds exactly the states
 * that were added, in that order, whatever happened. Outside a bake a set-aside content is dropped at the first add().
 *
 * <p>Ported to 1.21.1: the table is NeoForgeRegistryCallbacks.BlockCallbacks.ClearableObjectIntIdentityMap, its map from state to number
 * compares by identity without a strategy object, and opening a world no longer refills it.
 */
@Mixin(targets = "net.neoforged.neoforge.registries.NeoForgeRegistryCallbacks$BlockCallbacks$ClearableObjectIntIdentityMap", remap = false)
public abstract class StateIdMapMixin extends IdMapper<Object> implements StateIdBake.Table {
    /** The content of before clear(), or null. */
    @Unique
    private Reference2IntOpenHashMap<Object> bons$oldIds;
    @Unique
    private List<Object> bons$oldValues;
    /** The number the next add() gives while the old content is back in place; 0 while it is set aside. */
    @Unique
    private int bons$checked;

    @Inject(method = "clear()V", at = @At("HEAD"), cancellable = true)
    private void bons$setContentAside(CallbackInfo ci) {
        IdMapperContentAccessor table = (IdMapperContentAccessor) this;
        if (this.bons$checked != 0) bons$drop();   // cleared in the middle of a bake: the content in place is an ordinary one
        Reference2IntMap<Object> ids = table.bons$ids();
        List<Object> values = table.bons$values();
        int n = values.size();
        if (n == 0 && ids.isEmpty()) return;
        bons$drop();
        // only a table that add() alone has filled: as many states as numbers, and the next number after them
        if (!StateIdBake.enabled || ids.size() != n || table.bons$next() != n || ids.getClass() != Reference2IntOpenHashMap.class) return;
        Reference2IntOpenHashMap<Object> old = (Reference2IntOpenHashMap<Object>) ids;
        Reference2IntOpenHashMap<Object> empty = new Reference2IntOpenHashMap<>();
        empty.defaultReturnValue(old.defaultReturnValue());
        table.bons$setIds(empty);
        table.bons$setValues(new ArrayList<>());
        table.bons$setNext(0);
        this.bons$oldIds = old;
        this.bons$oldValues = values;
        ci.cancel();
    }

    @Override
    public void add(Object state) {
        List<Object> old = this.bons$oldValues;
        if (old != null) {
            int number = this.bons$checked;
            if (number == 0 ? bons$takeBack(state) : number < old.size() && old.get(number) == state) {
                this.bons$checked = number + 1;
                return;
            }
            bons$cut();
        }
        super.add(state);
    }

    @Unique
    private boolean bons$takeBack(Object first) {
        IdMapperContentAccessor table = (IdMapperContentAccessor) this;
        if (!StateIdBake.running() || this.bons$oldValues.get(0) != first || table.bons$next() != 0 || !table.bons$values().isEmpty()
                || !table.bons$ids().isEmpty()) return false;
        table.bons$setIds(this.bons$oldIds);
        table.bons$setValues(this.bons$oldValues);
        table.bons$setNext(this.bons$oldValues.size());
        StateIdBake.opened(this);
        return true;
    }

    /** Leaves the table with the states added since clear() and forgets the old content. */
    @Unique
    private void bons$cut() {
        int same = this.bons$checked;
        List<Object> old = this.bons$oldValues;
        bons$drop();
        if (same == 0) return;   // still set aside: the table itself was never touched
        IdMapperContentAccessor table = (IdMapperContentAccessor) this;
        List<Object> added = new ArrayList<>(old.subList(0, same));
        table.bons$ids().clear();
        old.clear();
        table.bons$setNext(0);
        for (Object state : added) super.add(state);
        StateIdBake.rebuilt(same);
    }

    @Unique
    private void bons$drop() {
        this.bons$oldIds = null;
        this.bons$oldValues = null;
        this.bons$checked = 0;
    }

    @Override
    public void bons$endOfBake() {
        List<Object> old = this.bons$oldValues;
        if (old == null) return;
        if (this.bons$checked == old.size()) {
            StateIdBake.kept(old.size());
            bons$drop();
        } else {
            bons$cut();
        }
    }
}
