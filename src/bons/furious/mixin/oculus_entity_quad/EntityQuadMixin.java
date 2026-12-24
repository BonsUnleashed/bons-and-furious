package bons.furious.mixin.oculus_entity_quad;

import bons.furious.patch.oculus_entity_quad.EntityQuadTarget;
import bons.furious.patch.oculus_entity_quad.EntityQuads;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferVertexConsumer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.DefaultedVertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import net.irisshaders.iris.vertices.IrisExtendedBufferBuilder;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * oculus_entity_quad_direct (Oculus 1.8.0 + Embeddium 0.3.31 on Minecraft 1.20.1 / Forge, client only).
 *
 * With a shader pack every entity vertex goes into a BufferBuilder in Oculus' 56-byte entity layout: BufferBuilder.vertex(14
 * values) (m_5954_) hands it to the element path (six elements, each with its own cursor step), then endVertex runs Oculus'
 * iris$beforeNext (three more elements), and at the fourth vertex fillExtendedData reads the quad back and writes texture
 * middle, normal and tangent into all four. oculus_entity_vertex_direct shortens the first six steps; this switch replaces
 * the whole vertex: all its bytes are written at their offsets, the cursor moves by one vertex, and the fourth vertex
 * finishes the quad (EntityQuads.close: the same arithmetic, Oculus' own tangent and packing functions).
 *
 * It only applies while every step between would do exactly that (EntityQuads.ready and the tests below): plain
 * BufferBuilder, Oculus' entity format as an entity batch, quads, cursor at the start of a vertex, no default colour
 * (m_5954_ has already refused it), no pending strip copy, the vertex fits the buffer and the quad's earlier vertices lie
 * before it. Everything else takes the call that was there (vanilla's, or oculus_entity_vertex_direct's redirect of it).
 * After each vertex the bytes and the builder's state are the ones the normal path leaves, so normal and direct vertices may
 * be mixed freely. Injected with WrapWithCondition: no allocation, and it works on the redirected call too (priority above
 * oculus_entity_vertex_direct's 1100).
 *
 * bons$reserveQuads / bons$commitQuads give the group's cube writers the same thing for several quads at once.
 */
@Mixin(value = BufferBuilder.class, priority = 1200, remap = false)
public abstract class EntityQuadMixin extends DefaultedVertexConsumer implements BufferVertexConsumer, EntityQuadTarget {
    @Shadow
    private ByteBuffer f_85648_;
    @Shadow
    private int f_85652_;
    @Shadow
    private int f_85654_;
    @Shadow
    private VertexFormatElement f_85655_;
    @Shadow
    private VertexFormat f_85658_;
    @Shadow
    private VertexFormat.Mode f_85657_;

    @Shadow
    private void m_85665_() {
        throw new AssertionError();
    }

    @Shadow
    private void m_85722_(int bytes) {
        throw new AssertionError();
    }

    @WrapWithCondition(method = "m_5954_", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/DefaultedVertexConsumer;m_5954_(FFFFFFFFFIIFFF)V"))
    private boolean bons$entityQuadVertex(DefaultedVertexConsumer self, float x, float y, float z, float r, float g, float b, float a,
                                          float u, float v, int overlay, int light, float nx, float ny, float nz) {
        if (this.f_85658_ != IrisVertexFormats.ENTITY || this.f_85657_ != VertexFormat.Mode.QUADS || this.f_85655_ != DefaultVertexFormat.f_85804_
                || !EntityQuads.ready((BufferBuilder) (Object) this)) return true;
        IrisExtendedBufferBuilder iris = (IrisExtendedBufferBuilder) this;
        int corner = iris.iris$vertexCount(), next = this.f_85652_, capacity = this.f_85648_.capacity();
        if ((corner & ~3) != 0 || next < corner * EntityQuads.STRIDE || next > capacity - EntityQuads.STRIDE) return true;
        if (EntityQuads.SHADOW) {
            this.bons$shadowVertex(corner, x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
            return false;
        }
        long p = MemoryUtil.memAddress0(this.f_85648_) + next;
        EntityQuads.vertex(p, x, y, z, EntityQuads.color(r, g, b, a), u, v, overlay, light, EntityQuads.ids());
        if (corner == 3) {
            EntityQuads.close(p - 3 * EntityQuads.STRIDE);
            iris.iris$resetVertexCount();
        } else {
            EntityQuads.open(p, nx, ny, nz);
            iris.iris$incrementVertexCount();
        }
        this.f_85652_ = next + EntityQuads.STRIDE;
        this.f_85654_++;
        if (EntityQuads.METRICS) EntityQuads.VERTICES.incrementAndGet();
        if (next > capacity - 2 * EntityQuads.STRIDE) this.m_85665_();   // as endVertex: room for the next vertex
        return false;
    }

    /** Shadow probe: the direct vertex goes into a copy, the element path (the original call) into the buffer; compared. */
    private void bons$shadowVertex(int corner, float x, float y, float z, float r, float g, float b, float a, float u, float v,
                                   int overlay, int light, float nx, float ny, float nz) {
        int next = this.f_85652_, vertices = this.f_85654_, from = next - corner * EntityQuads.STRIDE, bytes = (corner + 1) * EntityQuads.STRIDE;
        long scratch = EntityQuads.shadowCopy(MemoryUtil.memAddress0(this.f_85648_) + from, bytes), p = scratch + corner * EntityQuads.STRIDE;
        EntityQuads.vertex(p, x, y, z, EntityQuads.color(r, g, b, a), u, v, overlay, light, EntityQuads.ids());
        if (corner == 3) EntityQuads.close(scratch);
        else EntityQuads.open(p, nx, ny, nz);
        super.m_5954_(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
        EntityQuads.VERTICES.incrementAndGet();
        EntityQuads.shadowCompare(MemoryUtil.memAddress0(this.f_85648_) + from, scratch, bytes, this.f_85652_ == next + EntityQuads.STRIDE && this.f_85654_ == vertices + 1
                && ((IrisExtendedBufferBuilder) this).iris$vertexCount() == (corner + 1 & 3) && this.f_85655_ == DefaultVertexFormat.f_85804_
                && EntityQuads.ready((BufferBuilder) (Object) this), "vertex");
    }

    @Override
    public long bons$reserveQuads(int quads) {
        if (this.f_85658_ != IrisVertexFormats.ENTITY || this.f_85657_ != VertexFormat.Mode.QUADS || this.f_85655_ != DefaultVertexFormat.f_85804_
                || this.f_85824_ || !EntityQuads.ready((BufferBuilder) (Object) this) || EntityQuads.alphaReplaced((BufferBuilder) (Object) this)
                || ((IrisExtendedBufferBuilder) this).iris$vertexCount() != 0 || this.f_85652_ < 0
                || this.f_85652_ > this.f_85648_.capacity() - EntityQuads.STRIDE) return 0L;
        this.m_85722_(quads * EntityQuads.QUAD + EntityQuads.STRIDE);        // the growth the vertices would have caused
        return MemoryUtil.memAddress0(this.f_85648_) + this.f_85652_;
    }

    @Override
    public void bons$commitQuads(int quads) {
        this.f_85652_ += quads * EntityQuads.QUAD;
        this.f_85654_ += quads * 4;
    }
}
