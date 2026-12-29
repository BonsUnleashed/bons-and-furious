package bons.furious.mixin.biomancy_lazy_mounds;

import bons.furious.patch.biomancy_lazy_mounds.LazyMounds;
import com.github.elenterius.biomancy.world.mound.MoundChamber;
import com.github.elenterius.biomancy.world.mound.MoundGenerator;
import com.github.elenterius.biomancy.world.mound.MoundShape;
import com.github.elenterius.spatialdb.geometry.Shape;
import com.github.elenterius.spatialdb.geometry.ShapeHierarchy;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** biomancy_lazy_mounds (Biomancy 2.9.8.1): every read of the two shape fields computes them first if they are still missing. See LazyMounds. */
@Mixin(value = MoundShape.class, remap = false)
public abstract class LazyMoundMixin implements LazyMounds.Lazy {
    @Shadow
    @Final
    private MoundShape.ProcGenValues procGenValues;

    @Shadow
    BlockPos origin;

    @Shadow
    ShapeHierarchy<Shape> boundingShapes;

    @Shadow
    ShapeHierarchy<MoundChamber> chamberShapes;

    @Unique
    private volatile boolean bons$missing;

    @Override
    public void bons$later() {
        this.boundingShapes = null;
        this.chamberShapes = null;
        this.bons$missing = true;
    }

    @WrapOperation(method = {"contains", "intersectsCuboid", "center", "distanceToSqr", "getAABB", "getBoundingShapeAt(DDD)Lcom/github/elenterius/spatialdb/geometry/Shape;"},
            require = 6, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/github/elenterius/biomancy/world/mound/MoundShape;boundingShapes:Lcom/github/elenterius/spatialdb/geometry/ShapeHierarchy;"))
    private ShapeHierarchy<Shape> bons$bounding(MoundShape self, Operation<ShapeHierarchy<Shape>> original) {
        if (this.bons$missing) bons$compute();
        return original.call(self);
    }

    @WrapOperation(method = {"hasChamberAt", "getChamberAt(DDD)Lcom/github/elenterius/biomancy/world/mound/MoundChamber;", "getChambersAt(DDD)Ljava/util/List;"},
            require = 3, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/github/elenterius/biomancy/world/mound/MoundShape;chamberShapes:Lcom/github/elenterius/spatialdb/geometry/ShapeHierarchy;"))
    private ShapeHierarchy<MoundChamber> bons$chambers(MoundShape self, Operation<ShapeHierarchy<MoundChamber>> original) {
        if (this.bons$missing) bons$compute();
        return original.call(self);
    }

    @Unique
    private synchronized void bons$compute() {
        if (!this.bons$missing) return;
        LazyMoundMixin full = (LazyMoundMixin) (Object) MoundGenerator.constructShape(this.origin, this.procGenValues);
        this.boundingShapes = full.boundingShapes;
        this.chamberShapes = full.chamberShapes;
        LazyMounds.BUILT.incrementAndGet();
        this.bons$missing = false;
    }
}
