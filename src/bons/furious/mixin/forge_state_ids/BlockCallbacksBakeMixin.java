package bons.furious.mixin.forge_state_ids;

import bons.furious.patch.forge_state_ids.StateIdBake;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.IForgeRegistryInternal;
import net.minecraftforge.registries.RegistryManager;
import org.spongepowered.asm.mixin.Mixin;

/** forge_snapshot_same_state_ids: the start and the end of the block registry's bake (see StateIdMapMixin). */
@Mixin(targets = "net.minecraftforge.registries.GameData$BlockCallbacks", remap = false)
public abstract class BlockCallbacksBakeMixin {
    @WrapMethod(method = "onBake")
    private void bons$bakeStateIds(IForgeRegistryInternal<Block> owner, RegistryManager stage, Operation<Void> original) {
        boolean ours = StateIdBake.begin();
        try {
            original.call(owner, stage);
        } finally {
            if (ours) StateIdBake.end();
        }
    }
}
