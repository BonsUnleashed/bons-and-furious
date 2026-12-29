package bons.furious.mixin.biomancy_lazy_mounds;

import bons.furious.patch.biomancy_lazy_mounds.LazyMounds;
import com.github.elenterius.biomancy.world.mound.MoundShape;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** biomancy_lazy_mounds (Biomancy 2.9.8.1): a mound read from the store starts without its shapes. See LazyMounds. */
@Mixin(value = MoundShape.Serializer.class, remap = false)
public abstract class MoundReadMixin {
    @WrapOperation(method = "read(Lnet/minecraft/nbt/CompoundTag;)Lcom/github/elenterius/biomancy/world/mound/MoundShape;", at = @At(value = "INVOKE",
            target = "Lcom/github/elenterius/biomancy/world/mound/MoundGenerator;constructShape(Lnet/minecraft/core/BlockPos;Lcom/github/elenterius/biomancy/world/mound/MoundShape$ProcGenValues;)Lcom/github/elenterius/biomancy/world/mound/MoundShape;"))
    private MoundShape bons$later(BlockPos origin, MoundShape.ProcGenValues values, Operation<MoundShape> original) {
        if (!LazyMounds.ENABLED) return original.call(origin, values);
        return LazyMounds.later(MoundInvoker.bons$create(origin, List.of(), List.of(), values));
    }
}
