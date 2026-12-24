package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.ColorwheelPrograms;
import dev.djefrey.colorwheel.compile.core.ClrwlCompilation;
import dev.djefrey.colorwheel.compile.core.ClrwlShaderResult;
import dev.djefrey.colorwheel.gl.ClrwlShaderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** colorwheel_parallel_program_compile: while {@link ColorwheelPrograms} lists programs, a finished text goes to it and not to the driver. */
@Mixin(value = ClrwlCompilation.class, remap = false)
public abstract class MachineTextMixin {
    @Shadow
    @Final
    private StringBuilder fullSource;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void bons$machineText(ClrwlShaderType type, String name, CallbackInfoReturnable<ClrwlShaderResult> cir) {
        ClrwlShaderResult text = ColorwheelPrograms.text(fullSource, type, name);
        if (text != null) cir.setReturnValue(text);
    }
}
