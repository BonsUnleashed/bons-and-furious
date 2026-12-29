package bons.furious.mixin.climate_parameter_share;

import bons.furious.patch.climate_parameter_share.ParameterShare;
import java.util.List;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** vanilla_climate_parameter_sharing (Minecraft 1.21.1, both sides): equal climate ranges are stored once. See ParameterShare. */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree$Node", remap = false)
public abstract class ClimateNodeMixin {
    @Shadow
    @Final
    protected Climate.Parameter[] parameterSpace;

    @Inject(method = "<init>(Ljava/util/List;)V", at = @At("RETURN"))
    private void bons$firstEqual(List<Climate.Parameter> space, CallbackInfo ci) {
        if (ParameterShare.ENABLED) ParameterShare.share(this.parameterSpace);
    }
}
