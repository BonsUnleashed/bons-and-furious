package bons.furious.mixin.model_variant_index;

import bons.furious.patch.model_variant_index.VariantIndex;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/**
 * vanilla_model_variant_state_index (Minecraft 1.21.1 BlockStateModelLoader, client side; no Minecraft code carried).
 *
 * One wrapper on the BlockStateModelLoader.predicate(StateDefinition, String) call inside the lambda loadBlockStateDefinitions
 * runs for every "variants" entry of a blockstate file (lambda$loadBlockStateDefinitions$8: stream of the block's states,
 * filter(predicate), forEach). The original predicate is built first; a predicate with the same answer for every state is returned
 * (helper {@link VariantIndex}).
 *
 * Ported to 1.21.1: the loop left ModelBakery for BlockStateModelLoader and its lambda is an instance method now.
 */
@Mixin(value = BlockStateModelLoader.class, remap = false)
public abstract class BlockStateModelLoaderVariantIndexMixin {
    @WrapOperation(method = "lambda$loadBlockStateDefinitions$8", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/model/BlockStateModelLoader;predicate(Lnet/minecraft/world/level/block/state/StateDefinition;Ljava/lang/String;)Ljava/util/function/Predicate;"))
    private Predicate<BlockState> bons$variantIndexPredicate(StateDefinition<Block, BlockState> definition, String variant,
                                                             Operation<Predicate<BlockState>> original) {
        return VariantIndex.predicate(definition, variant, original);
    }
}
