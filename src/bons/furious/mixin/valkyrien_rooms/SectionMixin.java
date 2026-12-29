package bons.furious.mixin.valkyrien_rooms;

import bons.furious.patch.valkyrien_rooms.Rooms;
import bons.furious.patch.valkyrien_rooms.SectionCounts;
import bons.furious.patch.valkyrien_rooms.SectionScan;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.api.world.connectivity.SparseVoxelPosition;
import org.valkyrienskies.core.impl.shadow.DB;
import org.valkyrienskies.core.impl.shadow.DU;
import org.valkyrienskies.core.util.datastructures.SparseVoxelOpenHashMap;

/**
 * valkyrien_room_sections (Valkyrien Skies 2.4.11, sealed rooms of ships). Loading: DU cuts a section into cubes of one kind and
 * counts all 4,096 blocks again for every cube it tries; the counts of all cubes come from one pass now. Unloading: DU asks for
 * each of the 4,096 blocks which cube it belongs to; the cubes come from the section's own list now, in the same order, and each
 * one is taken out by DU's own method.
 */
@Mixin(value = DU.class, remap = false)
public abstract class SectionMixin {
    @Shadow
    @Final
    private int f;
    @Shadow
    @Final
    private SparseVoxelOpenHashMap<DB> k;
    @Unique
    private final SectionCounts bons$counts = new SectionCounts();

    @Shadow
    public abstract SparseVoxelPosition b(int x, int y, int z);

    /** The way every loaded section takes. */
    @WrapOperation(method = "b(IIILjava/lang/Long;)V", at = @At(value = "INVOKE",
            target = "Lorg/valkyrienskies/core/impl/shadow/DU;a(Lorg/valkyrienskies/core/api/world/connectivity/SparseVoxelPosition;[ILjava/lang/Long;I)Ljava/util/Set;"))
    private Set<SparseVoxelPosition> bons$countOnce(DU graph, SparseVoxelPosition section, int[] blocks, Long ship, int full, Operation<Set<SparseVoxelPosition>> original) {
        if (!Rooms.on()) return original.call(graph, section, blocks, ship, full);
        this.bons$counts.begin(blocks, this.f);
        try {
            return original.call(graph, section, blocks, ship, full);
        } finally {
            this.bons$counts.end();
        }
    }

    /** The same code a second time in DU, public but not called by VS core itself. */
    @WrapOperation(method = "d(IIILjava/lang/Long;)V", at = @At(value = "INVOKE",
            target = "Lorg/valkyrienskies/core/impl/shadow/DU;a$default(Lorg/valkyrienskies/core/impl/shadow/DU;Lorg/valkyrienskies/core/api/world/connectivity/SparseVoxelPosition;[ILjava/lang/Long;II)Ljava/util/Set;"))
    private Set<SparseVoxelPosition> bons$countOnceToo(DU graph, SparseVoxelPosition section, int[] blocks, Long ship, int full, int defaults, Operation<Set<SparseVoxelPosition>> original) {
        if (!Rooms.on()) return original.call(graph, section, blocks, ship, full, defaults);
        this.bons$counts.begin(blocks, this.f);
        try {
            return original.call(graph, section, blocks, ship, full, defaults);
        } finally {
            this.bons$counts.end();
        }
    }

    @Inject(method = "a([IIIIIIII)I", at = @At("HEAD"), cancellable = true)
    private void bons$counted(int[] blocks, int sectionX, int sectionY, int sectionZ, int x, int y, int z, int size, CallbackInfoReturnable<Integer> cir) {
        int n = this.bons$counts.count(blocks, sectionX, sectionY, sectionZ, x, y, z, size);
        if (n < 0) return;
        if (Rooms.VERIFY) {
            int own = SectionCounts.slow(blocks, this.f, sectionX, sectionY, sectionZ, x, y, z, size);
            Rooms.SECTIONS.count(own == n ? null : "a cube of " + size + ": " + own + " blocks / " + n);
        }
        cir.setReturnValue(n);
    }

    @Inject(method = "c(III)V", at = @At("HEAD"), cancellable = true)
    private void bons$unload(int x, int y, int z, CallbackInfo ci) {
        if (!Rooms.on()) return;
        SparseVoxelPosition[] cubes = SectionScan.cubes(this.k, x, y, z);
        if (cubes == null) return;
        if (Rooms.VERIFY) Rooms.UNLOADS.count(SectionScan.check(this.k, x, y, z, cubes));
        for (SparseVoxelPosition c : cubes) this.b(c.x, c.y, c.z);
        ci.cancel();
    }
}
