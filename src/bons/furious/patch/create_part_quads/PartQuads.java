package bons.furious.patch.create_part_quads;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.ByteOrder;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicLong;
import net.createmod.catnip.render.SuperByteBuffer;
import net.createmod.catnip.render.TemplateMesh;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.ExtendedDataHelper;
import net.irisshaders.iris.vertices.IrisExtendedBufferBuilder;
import net.irisshaders.iris.vertices.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockAndTintGetter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * create_moving_parts_direct (Create 6.0.8 with Ponder 1.0.91, Oculus 1.8.0 and Embeddium 0.3.31, client). A part that Create
 * or an add-on draws with a SuperByteBuffer (cogs, propeller blades, ducts, arms) is written into the buffer as a whole.
 *
 * With a shader pack every vertex of such a part goes through 9 or 10 steps of BufferBuilder, each with its own cursor, and at
 * the fourth vertex Oculus reads the quad back and replaces the normals the part had worked out. Here the same bytes are
 * written at their places: position, colour, texture and light with the part's own arithmetic; texture middle, normal and
 * tangent of a quad with Oculus' arithmetic and its own tangent and packing functions.
 *
 * Oculus' terrain layout, 52 bytes: position 0, colour 12, texture 16, light 24, normal and a zero byte 28, block and render
 * type 32, texture middle 36, tangent 44, way to the middle of the block and a zero byte 48. Its entity layout, 56 bytes:
 * position 0, colour 12, texture 16, overlay 24, light 28, normal and a zero byte 32, three ids 36, texture middle 42,
 * tangent 50, two bytes that are never written 54.
 *
 * Colorwheel marks a buffer as soon as a block model is drawn into it and never takes the mark away, so in a pack with both
 * nearly every buffer of the game is marked after a while. In the terrain layout the last byte of a vertex is then the light
 * the block gives off (-1 for something that is no block), otherwise zero.
 */
public final class PartQuads {
    static final int TERRAIN = 52, ENTITY = 56;
    /** -Dbons_and_furious.movingParts=false: Create's own loop. Not final: the test program switches between the two ways. */
    static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.movingParts"));
    /** -Dbons_and_furious.movingParts.verify=true: Create's own loop fills the buffer and every byte is compared with ours. */
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.movingParts.verify");
    static final AtomicLong CHECKED = new AtomicLong(), DIFFERENT = new AtomicLong();
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    /** Embeddium's own cursor and its table; Oculus' pending strip copy and pending brightness table; Colorwheel's mark and what it writes then. */
    private static final MethodHandle CURSOR, TABLE, DUPLICATE, BRIGHTNESSES, MARKED, BLOCK, EMISSION;
    static final boolean READY;

    static {
        MethodHandle cursor = null, table = null, duplicate = null, brightnesses = null, marked = null, block = null, emission = null;
        String why = PartHooks.foreign();
        if (why == null) try {
            cursor = getter("embeddium$currentExtendedElement", Object.class);
            table = getter("embeddium$vertexFormatExtendedElements", Object[].class);
            duplicate = getter("dupeNextVertex", boolean.class);
            brightnesses = getter("brightnesses", float[].class);
            try {
                marked = getter("colorwheel$isFlwBuffer", boolean.class);
            } catch (NoSuchFieldException withoutColorwheel) {
                // nothing marks a buffer then
            }
            if (marked != null) {
                block = getter("colorwheel$isTerrain", boolean.class);
                emission = getter("colorwheel$lightEmission", byte.class);
            }
            if (!PartTarget.class.isAssignableFrom(BufferBuilder.class) || !IrisExtendedBufferBuilder.class.isAssignableFrom(BufferBuilder.class)) why = "BufferBuilder is not prepared";
            else if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) why = "the processor is not little-endian";
            else if (!sameAsJoml()) why = "this JOML build turns a vector differently";
        } catch (Throwable t) {
            why = "Oculus', Embeddium's or Colorwheel's part of BufferBuilder is not as expected (" + t + ")";
        }
        CURSOR = cursor;
        TABLE = table;
        DUPLICATE = duplicate;
        BRIGHTNESSES = brightnesses;
        MARKED = marked;
        BLOCK = block;
        EMISSION = emission;
        READY = why == null;
        if (READY) LOGGER.info("Bons and Furious: create_moving_parts_direct: moving parts of Create are written whole while a shader pack is on");
        else LOGGER.info("Bons and Furious: create_moving_parts_direct steps aside: {}", why);
    }

    private PartQuads() {
    }

    private static MethodHandle getter(String field, Class<?> as) throws ReflectiveOperationException {
        Field f = BufferBuilder.class.getDeclaredField(field);
        f.setAccessible(true);
        return MethodHandles.lookup().unreflectGetter(f).asType(MethodType.methodType(as, BufferBuilder.class));
    }

    /** The steps left out would do nothing else here: Embeddium's cursor at the first element, no copy and no brightness pending. */
    public static boolean plain(BufferBuilder b) {
        try {
            return (Object) CURSOR.invokeExact(b) == ((Object[]) TABLE.invokeExact(b))[0] && !(boolean) DUPLICATE.invokeExact(b) && (float[]) BRIGHTNESSES.invokeExact(b) == null;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** What Colorwheel's hook in endVertex puts into the last byte of every vertex of the terrain layout, in its place (the top byte): nothing in a buffer without its mark. */
    private static int emission(BufferBuilder b) {
        if (MARKED == null) return 0;
        try {
            return !(boolean) MARKED.invokeExact(b) ? 0 : ((boolean) BLOCK.invokeExact(b) ? (byte) EMISSION.invokeExact(b) : (byte) -1) << 24;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** What the part was told before it is drawn; the names are Create's. */
    public record Look(float r, float g, float b, float a, SuperByteBuffer.SpriteShiftFunc spriteShiftFunc, boolean hasCustomOverlay, int overlay, boolean hasCustomLight, int packedLight,
                       BlockAndTintGetter levelWithLight, Matrix4f lightTransform, Long2IntMap levelLights) {
    }

    /**
     * True: the part is in the buffer. False: nothing has happened. MODEL is the whole transform of the part, LOCAL the part's own
     * (only for light from the level).
     */
    public static boolean write(TemplateMesh mesh, Matrix4f model, Matrix4f local, Look look, VertexConsumer into) {
        if (!READY || !enabled || into.getClass() != BufferBuilder.class) return false;
        int n = mesh.vertexCount();
        if ((n & 3) != 0 || n > 1 << 20) return false;
        PartTarget target = (PartTarget) into;
        int stride = target.bons$partLayout();
        if (stride == 0) return false;
        int bytes = n * stride;
        long start = target.bons$reservePart(bytes);
        if (start == 0L) return false;
        if (VERIFY) {
            Check.begin(target, start, bytes, n);
            fill(mesh, model, local, look, (BufferBuilder) into, stride, Check.copy);
            return false;
        }
        fill(mesh, model, local, look, (BufferBuilder) into, stride, start);
        target.bons$commitPart(bytes, n);
        return true;
    }

    private static void fill(TemplateMesh mesh, Matrix4f m, Matrix4f local, Look look, BufferBuilder into, int stride, long p) {
        IrisExtendedBufferBuilder iris = (IrisExtendedBufferBuilder) into;
        float m00 = m.m00(), m10 = m.m10(), m20 = m.m20(), m30 = m.m30() * 1.0F;
        float m01 = m.m01(), m11 = m.m11(), m21 = m.m21(), m31 = m.m31() * 1.0F;
        float m02 = m.m02(), m12 = m.m12(), m22 = m.m22(), m32 = m.m32() * 1.0F;
        SuperByteBuffer.SpriteShiftFunc shift = look.spriteShiftFunc;
        SuperByteBuffer.ShiftOutput shifted = shift == null ? null : new SuperByteBuffer.ShiftOutput();
        boolean terrain = stride == TERRAIN;
        int emission = terrain ? emission(into) : 0;
        int kind = iris.iris$currentBlock() & 0xFFFF | iris.iris$currentRenderType() << 16;
        int blockX = iris.iris$currentLocalPosX(), blockY = iris.iris$currentLocalPosY(), blockZ = iris.iris$currentLocalPosZ();
        CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        long ids = state.getCurrentRenderedEntity() & 0xFFFFL | (state.getCurrentRenderedBlockEntity() & 0xFFFFL) << 16 | (state.getCurrentRenderedItem() & 0xFFFFL) << 32;
        BlockAndTintGetter level = look.levelWithLight;
        Vector4f lightAt = level == null ? null : new Vector4f();
        boolean lit = false;
        int litX = 0, litY = 0, litZ = 0, levelLight = 0;
        // a part has few colours and few light values: work each one out once in a row
        int lastColor = mesh.vertexCount() == 0 ? 0 : mesh.color(0), color = color(lastColor, look), lastLight = 0, partLight = look.hasCustomLight ? SuperByteBuffer.maxLight(0, look.packedLight) : 0;
        for (int i = 0, n = mesh.vertexCount(); i < n; i++, p += stride) {
            float x = mesh.x(i), y = mesh.y(i), z = mesh.z(i);
            float atX = Math.fma(m00, x, Math.fma(m10, y, Math.fma(m20, z, m30)));
            float atY = Math.fma(m01, x, Math.fma(m11, y, Math.fma(m21, z, m31)));
            float atZ = Math.fma(m02, x, Math.fma(m12, y, Math.fma(m22, z, m32)));
            int c = mesh.color(i);
            if (c != lastColor) {
                lastColor = c;
                color = color(c, look);
            }
            float u = mesh.u(i), v = mesh.v(i);
            if (shift != null) {
                shift.shift(u, v, shifted);
                u = shifted.u;
                v = shifted.v;
            }
            int light = mesh.light(i);
            if (look.hasCustomLight) {
                if (light != lastLight) {
                    lastLight = light;
                    partLight = SuperByteBuffer.maxLight(light, look.packedLight);
                }
                light = partLight;
            }
            if (level != null) {
                lightAt.set((x - 0.5F) * 15.0F / 16.0F + 0.5F, (y - 0.5F) * 15.0F / 16.0F + 0.5F, (z - 0.5F) * 15.0F / 16.0F + 0.5F, 1.0F).mul(local);
                if (look.lightTransform != null) lightAt.mul(look.lightTransform);
                int bx = Mth.m_14107_((double) lightAt.x()), by = Mth.m_14107_((double) lightAt.y()), bz = Mth.m_14107_((double) lightAt.z());   // floor
                if (!lit || bx != litX || by != litY || bz != litZ) {
                    lit = true;
                    litX = bx;
                    litY = by;
                    litZ = bz;
                    BlockPos pos = new BlockPos(bx, by, bz);
                    levelLight = look.levelLights.computeIfAbsent(pos.m_121878_(), at -> LevelRenderer.m_109541_(level, pos));   // asLong, getLightColor
                }
                light = SuperByteBuffer.maxLight(light, levelLight);
            }
            MemoryUtil.memPutFloat(p, atX);
            MemoryUtil.memPutFloat(p + 4, atY);
            MemoryUtil.memPutFloat(p + 8, atZ);
            MemoryUtil.memPutInt(p + 12, color);
            MemoryUtil.memPutFloat(p + 16, u);
            MemoryUtil.memPutFloat(p + 20, v);
            if (terrain) {
                MemoryUtil.memPutInt(p + 24, light);
                MemoryUtil.memPutInt(p + 32, kind);
                MemoryUtil.memPutInt(p + 48, ExtendedDataHelper.computeMidBlock(atX, atY, atZ, blockX, blockY, blockZ) | emission);        // computeMidBlock leaves the top byte zero
                if ((i & 3) == 3) close(p - 3 * TERRAIN, TERRAIN, 28, 36, 44);
            } else {
                MemoryUtil.memPutInt(p + 24, look.hasCustomOverlay ? look.overlay : mesh.overlay(i));
                MemoryUtil.memPutInt(p + 28, light);
                MemoryUtil.memPutLong(p + 36, ids);
                if ((i & 3) == 3) close(p - 3 * ENTITY, ENTITY, 32, 42, 50);
            }
        }
    }

    /** The four colour bytes: Create's product as a fraction, then Minecraft's (byte) (int) (c * 255). */
    private static int color(int c, Look look) {
        float r = (float) (c & 255) / 255.0F * look.r, g = (float) (c >>> 8 & 255) / 255.0F * look.g, b = (float) (c >>> 16 & 255) / 255.0F * look.b, a = (float) (c >>> 24 & 255) / 255.0F * look.a;
        return (int) (r * 255.0F) & 255 | ((int) (g * 255.0F) & 255) << 8 | ((int) (b * 255.0F) & 255) << 16 | (int) (a * 255.0F) << 24;
    }

    /** The quad at Q is complete: Oculus' fillExtendedData, the same arithmetic in the same order. */
    private static void close(long q, int stride, int normalAt, int middleAt, int tangentAt) {
        long q1 = q + stride, q2 = q1 + stride, q3 = q2 + stride;
        float x0 = MemoryUtil.memGetFloat(q), y0 = MemoryUtil.memGetFloat(q + 4), z0 = MemoryUtil.memGetFloat(q + 8), u0 = MemoryUtil.memGetFloat(q + 16), v0 = MemoryUtil.memGetFloat(q + 20);
        float x1 = MemoryUtil.memGetFloat(q1), y1 = MemoryUtil.memGetFloat(q1 + 4), z1 = MemoryUtil.memGetFloat(q1 + 8), u1 = MemoryUtil.memGetFloat(q1 + 16), v1 = MemoryUtil.memGetFloat(q1 + 20);
        float x2 = MemoryUtil.memGetFloat(q2), y2 = MemoryUtil.memGetFloat(q2 + 4), z2 = MemoryUtil.memGetFloat(q2 + 8), u2 = MemoryUtil.memGetFloat(q2 + 16), v2 = MemoryUtil.memGetFloat(q2 + 20);
        float midU = (0.0F + u0 + u1 + u2 + MemoryUtil.memGetFloat(q3 + 16)) / 4.0F, midV = (0.0F + v0 + v1 + v2 + MemoryUtil.memGetFloat(q3 + 20)) / 4.0F;
        // the cross product of the two diagonals, normalised unless its length is zero
        float dx0 = x2 - x0, dy0 = y2 - y0, dz0 = z2 - z0;
        float dx1 = MemoryUtil.memGetFloat(q3) - x1, dy1 = MemoryUtil.memGetFloat(q3 + 4) - y1, dz1 = MemoryUtil.memGetFloat(q3 + 8) - z1;
        float nx = dy0 * dz1 - dz0 * dy1, ny = dz0 * dx1 - dx0 * dz1, nz = dx0 * dy1 - dy0 * dx1;
        float length = (float) java.lang.Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length != 0.0F) {
            nx /= length;
            ny /= length;
            nz /= length;
        }
        int normal = NormI8.pack(nx, ny, nz, 0.0F), tangent = NormalHelper.computeTangent(nx, ny, nz, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2);
        for (long p = q; p <= q3; p += stride) {
            MemoryUtil.memPutInt(p + normalAt, normal);
            MemoryUtil.memPutFloat(p + middleAt, midU);
            MemoryUtil.memPutFloat(p + middleAt + 4, midV);
            MemoryUtil.memPutInt(p + tangentAt, tangent);
        }
    }

    /** The position arithmetic of fill against JOML's own Vector4f.mul, once, on 256 matrices, bit for bit. */
    private static boolean sameAsJoml() {
        SplittableRandom r = new SplittableRandom(0xC09);
        for (int i = 0; i < 256; i++) {
            Matrix4f m = new Matrix4f().translation(f(r), f(r), f(r)).rotateXYZ(f(r), f(r), f(r)).scale(f(r), f(r), f(r));
            if (i < 4) m = i < 2 ? new Matrix4f() : new Matrix4f().translation(f(r), f(r), f(r));        // JOML may take a shorter way for these two
            else if ((i & 1) == 1) m = new Matrix4f(f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r));
            float x = f(r), y = (i & 3) == 0 ? -0.0F : f(r), z = f(r);
            Vector4f v = new Vector4f(x, y, z, 1.0F).mul(m);
            if (Float.floatToRawIntBits(v.x()) != Float.floatToRawIntBits(Math.fma(m.m00(), x, Math.fma(m.m10(), y, Math.fma(m.m20(), z, m.m30() * 1.0F))))
                    || Float.floatToRawIntBits(v.y()) != Float.floatToRawIntBits(Math.fma(m.m01(), x, Math.fma(m.m11(), y, Math.fma(m.m21(), z, m.m31() * 1.0F))))
                    || Float.floatToRawIntBits(v.z()) != Float.floatToRawIntBits(Math.fma(m.m02(), x, Math.fma(m.m12(), y, Math.fma(m.m22(), z, m.m32() * 1.0F))))) return false;
        }
        return true;
    }

    private static float f(SplittableRandom r) {
        return (float) (r.nextDouble() * 8.0 - 4.0);
    }

    /** The check mode: our bytes in a copy, Create's loop in the buffer. Render thread only, one part at a time. */
    public static final class Check {
        private static PartTarget target;
        private static long start;
        static long copy;
        private static int bytes, vertices;

        private Check() {
        }

        static void begin(PartTarget t, long at, int size, int n) {
            end();
            target = t;
            start = at;
            bytes = size;
            vertices = n;
            copy = MemoryUtil.nmemAllocChecked(size);
            MemoryUtil.memCopy(at, copy, size);        // bytes nobody writes stay what they were
        }

        /** After Create's loop (or an exception in it: then the next part drops the copy). */
        public static void end() {
            if (copy == 0L) return;
            String difference = null;
            int stride = vertices == 0 ? 1 : bytes / vertices;
            if (target.bons$partLayout() == 0 || target.bons$reservePart(0) != start + bytes) difference = "the buffer does not go on behind the part";
            for (int i = 0; i < bytes && difference == null; i++) {
                byte own = MemoryUtil.memGetByte(start + i), ours = MemoryUtil.memGetByte(copy + i);
                if (own != ours) difference = "byte " + i % stride + " of vertex " + i / stride + " of " + vertices + " (" + stride + " bytes each): " + own + " / " + ours;
            }
            MemoryUtil.nmemFree(copy);
            copy = 0L;
            target = null;
            if (difference != null && DIFFERENT.incrementAndGet() <= 20) LOGGER.warn("Bons and Furious: create_moving_parts_direct verify: {}", difference);
            long n = CHECKED.incrementAndGet(), k = n;
            while (k % 10 == 0) k /= 10;
            if (n >= 1000 && k == 1) LOGGER.info("Bons and Furious: create_moving_parts_direct verify: {} parts checked, {} different", n, DIFFERENT.get());
        }
    }
}
