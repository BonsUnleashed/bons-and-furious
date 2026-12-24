package bons.furious.mixin.oculus_entity_quad;

import bons.furious.patch.oculus_entity_quad.EmfCubes;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * emf_cube_quad_direct (Entity Model Features 3.2.4 with Oculus 1.8.0 + Embeddium 0.3.31, client only): EMFModelPart.compile
 * (m_104290_) calls compile on each cube of the part. When the cube is one of Entity Model Features' own cubes and the consumer
 * is an entity BufferBuilder in Oculus' shader layout, EmfCubes writes the whole cube with one look at the builder and that call
 * is left out; otherwise the call runs as before. No allocation (WrapWithCondition). Entity Model Features is LGPL-3.0; none
 * of its code is carried.
 */
@Mixin(targets = "traben.entity_model_features.models.parts.EMFModelPart", remap = false)
public abstract class EmfCubeQuadMixin {
    @WrapWithCondition(method = "m_104290_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/geom/ModelPart$Cube;m_171332_(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private boolean bons$cubeInOneGo(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                                     float red, float green, float blue, float alpha) {
        return consumer == null || consumer.getClass() != BufferBuilder.class
                || !EmfCubes.write(cube, pose, (BufferBuilder) consumer, light, overlay, red, green, blue, alpha);
    }
}
