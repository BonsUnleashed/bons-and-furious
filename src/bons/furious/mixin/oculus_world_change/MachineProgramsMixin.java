package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ColorwheelPrograms;
import dev.djefrey.colorwheel.compile.core.ClrwlCompilationHarness;
import dev.djefrey.colorwheel.compile.core.ClrwlShaderSources;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** colorwheel_parallel_program_compile: {@link ColorwheelPrograms} comes before Colorwheel makes a program it does not have. */
@Mixin(value = ClrwlCompilationHarness.class, remap = false)
public abstract class MachineProgramsMixin<K, P extends GlProgram> {
    @Shadow
    @Final
    private ClrwlShaderSources sources;
    @Shadow
    @Final
    private ClrwlCompilationHarness.KeyCompiler<K, P> compiler;
    @Shadow
    @Final
    private Map<K, P> programs;

    @Inject(method = "compile", at = @At("HEAD"))
    private void bons$machinePrograms(K key, CallbackInfoReturnable<P> cir) {
        ColorwheelPrograms.before(this, key, sources, compiler, programs);
    }
}
