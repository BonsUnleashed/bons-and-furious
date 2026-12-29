package bons.furious.mixin.forge_state_ids;

import bons.furious.patch.forge_state_ids.StateIdBake;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;

/**
 * forge_snapshot_same_state_ids: the start and the end of the block registry's bake (see StateIdMapMixin).
 *
 * <p>Ported to 1.21.1: the callbacks are NeoForge's NeoForgeRegistryCallbacks.BlockCallbacks and onBake gets the registry alone.
 */
@Mixin(targets = "net.neoforged.neoforge.registries.NeoForgeRegistryCallbacks$BlockCallbacks", remap = false)
public abstract class BlockCallbacksBakeMixin {
    @WrapMethod(method = "onBake(Lnet/minecraft/core/Registry;)V")
    private void bons$bakeStateIds(Registry<Block> registry, Operation<Void> original) {
        boolean ours = StateIdBake.begin();
        try {
            original.call(registry);
        } finally {
            if (ours) StateIdBake.end();
        }
    }
}
