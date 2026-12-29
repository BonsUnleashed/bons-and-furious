package bons.furious.mixin.valkyrien_state_share;

import bons.furious.patch.valkyrien_state_share.StateShare;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.internal.physics.blockstates.VsiBlockState;
import org.valkyrienskies.mod.common.config.MassDatapackResolver;

/** valkyrien_block_state_sharing (Valkyrien Skies 2.4.11, both sides): equal block state descriptions are stored once. See StateShare. */
@Mixin(value = MassDatapackResolver.class, remap = false)
public abstract class ShareBlockStatesMixin {
    @WrapMethod(method = "registerAllBlockStates")
    private void bons$onePool(Iterable<? extends BlockState> states, Operation<Void> original) {
        StateShare.begin();
        try {
            original.call(states);
        } finally {
            StateShare.end();
        }
    }

    @WrapOperation(method = "registerAllBlockStates", require = 2, allow = 2, at = @At(value = "INVOKE",
            target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object bons$firstEqual(Map<Object, Object> map, Object key, Object value, Operation<Object> original) {
        return original.call(map, key, value instanceof VsiBlockState s ? StateShare.share(s) : value);
    }
}
