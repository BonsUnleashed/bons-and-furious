package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.BlockIds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.List;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.BlockEntry;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** oculus_block_ids_kept: a new pipeline gets the block numbers of its shader pack from {@link BlockIds}. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public abstract class BlockIdsMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/irisshaders/iris/shaderpack/materialmap/BlockMaterialMapping;createBlockStateIdMap(Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;)Lit/unimi/dsi/fastutil/objects/Object2IntMap;"))
    private Object2IntMap<BlockState> bons$keptIds(Int2ObjectMap<List<BlockEntry>> entries, Operation<Object2IntMap<BlockState>> original) {
        return BlockIds.of(entries, () -> original.call(entries));
    }
}
