package bons.furious.mixin.oculus_world_change;

import bons.furious.patch.oculus_world_change.KeptTextures;
import com.google.common.collect.ImmutableList;
import java.nio.file.Path;
import java.util.Map;
import net.irisshaders.iris.helpers.StringPair;
import net.irisshaders.iris.shaderpack.ShaderPack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** oculus_custom_textures_kept: a loaded shader pack's pictures are unpacked in the background. */
@Mixin(value = ShaderPack.class, remap = false)
public abstract class PackLoadedMixin {
    @Inject(method = "<init>(Ljava/nio/file/Path;Ljava/util/Map;Lcom/google/common/collect/ImmutableList;Z)V", at = @At("RETURN"))
    private void bons$packLoaded(Path root, Map<String, String> changedConfigs, ImmutableList<StringPair> environmentDefines, boolean isZip, CallbackInfo ci) {
        KeptTextures.packLoaded((ShaderPack) (Object) this);
    }
}
