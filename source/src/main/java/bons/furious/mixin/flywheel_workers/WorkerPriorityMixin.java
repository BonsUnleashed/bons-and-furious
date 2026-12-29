package bons.furious.mixin.flywheel_workers;

import bons.furious.patch.flywheel_workers.WorkerPriority;
import dev.engine_room.flywheel.impl.task.ParallelTaskExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** flywheel_worker_priority (Flywheel 1.0.6 in Create 6.0.10, client): ParallelTaskExecutor.startWorkers' setPriority call gets {@link WorkerPriority#of}. */
@Mixin(value = ParallelTaskExecutor.class, remap = false)
public abstract class WorkerPriorityMixin {
    @ModifyArg(method = "startWorkers", require = 0, at = @At(value = "INVOKE",
            target = "Ldev/engine_room/flywheel/impl/task/ParallelTaskExecutor$WorkerThread;setPriority(I)V"))
    private int bons$workerPriority(int stock) {
        return WorkerPriority.of(stock);
    }
}
