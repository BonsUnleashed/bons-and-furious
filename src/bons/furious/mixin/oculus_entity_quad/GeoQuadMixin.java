package bons.furious.mixin.oculus_entity_quad;

import bons.furious.patch.oculus_entity_quad.GeoQuads;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import software.bernie.geckolib.cache.object.GeoVertex;

/**
 * geckolib_quad_direct (GeckoLib 4.8.4 with Oculus 1.8.0 + Embeddium 0.3.31, client only). GeckoLib draws a quad in
 * GeoRenderer.createVerticesOfQuad, an interface method where Mixin 0.8.5 accepts no injectors; since 1.0.28 our
 * geckolib_quad_vectors hands it to our own QuadVertices.emit, so the hook is there: when GeoQuads has written the whole quad,
 * the loop over the corners gets none. No allocation. Without geckolib_quad_vectors (or when it yields) nothing changes.
 */
@Mixin(targets = "bons.furious.patch.geckolib.QuadVertices", remap = false)
public abstract class GeoQuadMixin {
    @ModifyExpressionValue(method = "emit", require = 2, at = @At(value = "INVOKE",
            target = "Lsoftware/bernie/geckolib/cache/object/GeoQuad;vertices()[Lsoftware/bernie/geckolib/cache/object/GeoVertex;"))
    private static GeoVertex[] bons$quadInOneGo(GeoVertex[] corners, @Local(argsOnly = true) Matrix4f pose, @Local(argsOnly = true) Vector3f normal,
                                                @Local(argsOnly = true) VertexConsumer buffer, @Local(argsOnly = true, ordinal = 0) int light,
                                                @Local(argsOnly = true, ordinal = 1) int overlay, @Local(argsOnly = true, ordinal = 0) float red,
                                                @Local(argsOnly = true, ordinal = 1) float green, @Local(argsOnly = true, ordinal = 2) float blue,
                                                @Local(argsOnly = true, ordinal = 3) float alpha) {
        return GeoQuads.write(corners, pose, normal, buffer, light, overlay, red, green, blue, alpha);
    }
}
