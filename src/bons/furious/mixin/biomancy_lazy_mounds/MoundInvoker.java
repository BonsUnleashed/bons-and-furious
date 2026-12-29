package bons.furious.mixin.biomancy_lazy_mounds;

import com.github.elenterius.biomancy.world.mound.MoundChamber;
import com.github.elenterius.biomancy.world.mound.MoundShape;
import com.github.elenterius.spatialdb.geometry.Shape;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** biomancy_lazy_mounds: MoundShape's package-private constructor. See LazyMounds. */
@Mixin(value = MoundShape.class, remap = false)
public interface MoundInvoker {
    @Invoker("<init>")
    static MoundShape bons$create(BlockPos origin, List<Shape> boundingShapes, List<MoundChamber> chamberShapes, MoundShape.ProcGenValues procGenValues) {
        throw new AssertionError();
    }
}
