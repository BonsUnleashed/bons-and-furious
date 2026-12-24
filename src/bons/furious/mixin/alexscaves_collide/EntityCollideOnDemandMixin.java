package bons.furious.mixin.alexscaves_collide;

import bons.furious.patch.alexscaves_collide.OnDemandShapes;
import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * alexscaves_collide_on_demand (Alex's Caves 2.0.2, LGPL-3.0; both sides): two MixinSquared @TargetHandler @WrapOperation hooks in
 * Alex's Caves' EntityMixin.ac_collide, merged into Entity.collide (m_20272_).
 *
 * The handler reads "if (getY() > level.getMinBuildHeight() - 200) list = entity shapes + moving block shapes; else list =
 * List.of();" and passes the list to every collideBoundingBox call. The first hook answers the getMinBuildHeight call
 * with the largest int, so the handler takes its else branch without making the two searches; the second hook replaces that
 * List.of(), after testing the real height condition: for a mover at rest by a list that makes them when it is first read, for any
 * other by their answer (OnDemandShapes.of). Once a moving block exists, only movers at rest take this way; for the others the first
 * hook answers the real height and the handler makes its own searches.
 * Below the height limit the list is empty, as shipped. Whether both hooks are in the handler is tested once at the
 * first movement (OnDemandShapes.probe); if not, the handler runs as shipped. No Alex's Caves code is carried.
 */
@Mixin(value = Entity.class, priority = 1500, remap = false)
public abstract class EntityCollideOnDemandMixin {
    @Shadow
    private Vec3 m_20272_(Vec3 movement) {      // collide
        throw new AssertionError();
    }

    @Shadow
    public abstract double m_20186_();          // getY

    @TargetHandler(mixin = "com.github.alexmodguy.alexscaves.mixin.EntityMixin", name = "ac_collide")
    @WrapOperation(method = "@MixinSquared:Handler", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_141937_()I"))
    private int bons$acLeaveOutLookups(Level level, Operation<Integer> original, Vec3 movement) {   // the movement: the handler's own argument
        Entity self = (Entity) (Object) this;
        if (OnDemandShapes.on() ? OnDemandShapes.leaveOut(self, movement) : OnDemandShapes.firstHookSlow(self, movement, v -> this.m_20272_(v)))
            return Integer.MAX_VALUE;
        return original.call(level);
    }

    @TargetHandler(mixin = "com.github.alexmodguy.alexscaves.mixin.EntityMixin", name = "ac_collide")
    @WrapOperation(method = "@MixinSquared:Handler", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/List;of()Ljava/util/List;"))
    private List<VoxelShape> bons$acShapesOnDemand(Operation<List<VoxelShape>> original, Vec3 movement) {   // the movement: the handler's own argument
        if (OnDemandShapes.on() || OnDemandShapes.secondHookSlow()) {
            Entity self = (Entity) (Object) this;
            Level level = self.m_9236_();
            AABB box = self.m_20191_();   // the box the handler read two calls earlier
            if (this.m_20186_() > (double) (level.m_141937_() - 200)) {
                if (OnDemandShapes.VERIFY) return OnDemandShapes.checked(self, level, box, movement, v -> this.m_20272_(v));
                return OnDemandShapes.of(self, level, box, movement);
            }
        }
        return original.call();
    }
}