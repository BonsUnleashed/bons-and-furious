package bons.furious.mixin.create_part_quads;

import bons.furious.patch.create_part_quads.PartQuads;
import bons.furious.patch.create_part_quads.PartTarget;
import com.mojang.blaze3d.vertex.BufferBuilder;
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

/**
 * create_moving_parts_direct: room for a whole part in a BufferBuilder. Only while the buffer is an unbroken row of quads in one
 * of Oculus' two shader layouts, stands at the start of a quad and nothing is pending; after bons$commitPart it is as it would
 * be after the last endVertex, so parts written whole and vertices written one by one can follow each other freely.
 */
@Mixin(value = BufferBuilder.class, remap = false)
public abstract class PartBufferMixin extends DefaultedVertexConsumer implements PartTarget {
    /** buffer, nextElementByte, vertices, currentElement, format, mode, building */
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
    private boolean f_85661_;

    /** ensureCapacity */
    @Shadow
    private void m_85722_(int bytes) {
        throw new AssertionError();
    }

    @Override
    public int bons$partLayout() {
        VertexFormat f = this.f_85658_;
        boolean terrain = f == IrisVertexFormats.TERRAIN;
        if (!terrain && f != IrisVertexFormats.ENTITY || !this.f_85661_ || this.f_85657_ != VertexFormat.Mode.QUADS || this.f_85655_ != DefaultVertexFormat.f_85804_ || this.f_85824_) return 0;
        IrisExtendedBufferBuilder iris = (IrisExtendedBufferBuilder) this;
        if (!iris.iris$extending() || iris.iris$isTerrain() != terrain || iris.iris$injectNormalAndUV1() || iris.iris$vertexCount() != 0 || this.f_85652_ < 0) return 0;
        return PartQuads.plain((BufferBuilder) (Object) this) ? f.m_86020_() : 0;
    }

    @Override
    public long bons$reservePart(int bytes) {
        // Create's loop asks for the room of one more vertex behind every vertex. The same question here, at every place where it
        // makes the memory grow, so a part of several megabytes leaves the buffer as large as the loop would
        int stride = this.f_85658_.m_86020_(), next = this.f_85652_, room;
        while ((long) next + bytes + stride > (room = this.f_85648_.capacity())) {
            this.f_85652_ = next + Math.max(1, (room - next) / stride) * stride;
            this.m_85722_(stride);
            this.f_85652_ = next;
            if (this.f_85648_.capacity() <= room) return 0L;        // it did not grow: Create's own loop
        }
        return MemoryUtil.memAddress0(this.f_85648_) + next;
    }

    @Override
    public void bons$commitPart(int bytes, int vertices) {
        this.f_85652_ += bytes;
        this.f_85654_ += vertices;
    }
}
