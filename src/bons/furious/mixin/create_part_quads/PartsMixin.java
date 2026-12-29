package bons.furious.mixin.create_part_quads;

import bons.furious.patch.create_part_quads.PartQuads;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.TemplateMesh;
import net.minecraft.world.level.BlockAndTintGetter;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** create_moving_parts_direct (Create 6.0.8 with Ponder 1.0.91): the loop over a part's vertices, see PartQuads. */
@Mixin(value = ShadeSeparatingSuperByteBuffer.class, remap = false)
public abstract class PartsMixin {
    @Shadow
    @Final
    private static Long2IntMap WORLD_LIGHT_CACHE;
    @Shadow
    @Final
    private TemplateMesh template;
    @Shadow
    @Final
    private PoseStack transforms;
    @Shadow
    @Final
    private Matrix4f modelMat;
    @Shadow
    private float r;
    @Shadow
    private float g;
    @Shadow
    private float b;
    @Shadow
    private float a;
    @Shadow
    private boolean disableDiffuse;
    @Shadow
    private SuperByteBuffer.SpriteShiftFunc spriteShiftFunc;
    @Shadow
    private boolean hasCustomOverlay;
    @Shadow
    private int overlay;
    @Shadow
    private boolean hasCustomLight;
    @Shadow
    private int packedLight;
    @Shadow
    private boolean useLevelLight;
    @Shadow
    private BlockAndTintGetter levelWithLight;
    @Shadow
    private Matrix4f lightTransform;

    @Shadow
    public abstract SuperByteBuffer reset();

    @Inject(method = "renderInto", at = @At("HEAD"), cancellable = true)
    private void bons$whole(PoseStack input, VertexConsumer builder, CallbackInfo ci) {
        // without a shader pack Create shades every vertex by its normal: its own loop
        if (this.template.isEmpty() || !this.disableDiffuse && !ShadersModHelper.isShaderPackInUse() || this.useLevelLight && this.levelWithLight == null) return;
        if (this.useLevelLight) WORLD_LIGHT_CACHE.clear();
        Matrix4f local = this.transforms.m_85850_().m_252922_(), model = this.modelMat.set(input.m_85850_().m_252922_()).mul(local);
        if (PartQuads.write(this.template, model, local, new PartQuads.Look(this.r, this.g, this.b, this.a, this.spriteShiftFunc, this.hasCustomOverlay, this.overlay, this.hasCustomLight, this.packedLight,
                this.useLevelLight ? this.levelWithLight : null, this.lightTransform, WORLD_LIGHT_CACHE), builder)) {
            this.reset();
            ci.cancel();
        }
    }

    @Inject(method = "renderInto", at = @At("RETURN"))
    private void bons$compare(PoseStack input, VertexConsumer builder, CallbackInfo ci) {
        if (PartQuads.VERIFY) PartQuads.Check.end();
    }
}
