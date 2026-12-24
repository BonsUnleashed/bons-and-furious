package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ColorwheelPrograms;
import dev.djefrey.colorwheel.compile.ClrwlShaderKey;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectCullingGroup;
import dev.djefrey.colorwheel.indirect.ClrwlIndirectDraw;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceType;
import java.util.List;
import java.util.Set;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** colorwheel_parallel_program_compile: a group of machine parts tells which programs its pieces need. */
@Mixin(value = ClrwlIndirectCullingGroup.class, remap = false)
public abstract class MachinePiecesMixin<I extends Instance> implements ColorwheelPrograms.Pieces {
    @Shadow
    @Final
    private InstanceType<I> instanceType;
    @Shadow
    @Final
    private List<ClrwlIndirectDraw> indirectDraws;

    @Override
    public void bons$programs(ClrwlShaderKey now, Set<ClrwlShaderKey> programs) {
        ColorwheelPrograms.programs(instanceType, indirectDraws, now, programs);
    }
}
