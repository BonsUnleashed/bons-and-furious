package bons.furious.patch.oculus_entity_quad;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferVertexConsumer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicLong;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.IrisExtendedBufferBuilder;
import net.irisshaders.iris.vertices.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Bons and Furious switch oculus_entity_quad_direct (Oculus 1.8.0 + Embeddium 0.3.31 on Minecraft 1.20.1 / Forge, client
 * only). Helper of bons.furious.mixin.oculus_entity_quad.EntityQuadMixin: when a vertex may be written directly, the bytes
 * of a vertex and of a finished quad, and the shadow probe.
 *
 * Oculus' entity layout, 56 bytes per vertex: position (3 floats at 0), colour (4 bytes at 12), texture (2 floats at 16),
 * overlay (2 shorts at 24), light (2 shorts at 28), normal (3 bytes at 32, a padding byte at 35), entity / block entity /
 * item id (3 shorts at 36), middle of the quad's texture (2 floats at 42), tangent (4 bytes at 50), padding (2 bytes at 54,
 * never written). At the fourth vertex of a quad Oculus replaces the normal (padding byte included), the texture middle and
 * the tangent of all four vertices with values computed from the four positions and texture coordinates.
 */
public final class EntityQuads {
    /** Runtime switch; -Dbons_and_furious.oculusEntityQuadDirect=false also turns it off (the normal path then runs). */
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.oculusEntityQuadDirect", "true"));
    /**
     * Rig probe: -Dbons_and_furious.oculusEntityQuadDirect.shadow=true writes every such vertex into a scratch copy, runs the
     * normal path (Minecraft's element calls and Oculus' own quad code) into the buffer and compares every byte of the quad so
     * far, the untouched padding included, plus the builder's counters. The counts are printed when the game exits.
     */
    public static final boolean SHADOW = Boolean.getBoolean("bons_and_furious.oculusEntityQuadDirect.shadow");
    /** Rig probe: counts the vertices and cubes written directly and prints them when the game exits. */
    public static final boolean METRICS = SHADOW || Boolean.getBoolean("bons_and_furious.oculusEntityQuadDirect.metrics");
    public static final int STRIDE = 56, QUAD = 4 * STRIDE;

    public static final AtomicLong SHADOW_CHECKS = new AtomicLong(), SHADOW_MISMATCHES = new AtomicLong();
    /** Vertices written one by one, quads written as whole cubes, cubes left to the normal path, GeckoLib quads (METRICS only). */
    public static final AtomicLong VERTICES = new AtomicLong(), CUBE_QUADS = new AtomicLong(), CUBES_LEFT = new AtomicLong(), GEO_QUADS = new AtomicLong();

    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    /** Embeddium's own cursor over the format's elements and its table; Oculus' pending strip copy; Oculus' pending AO table. */
    private static final MethodHandle CURSOR, TABLE, DUPLICATE, BRIGHTNESSES;
    /** False when a field above is not there (that part of Embeddium or Oculus is off) or another mod hooks a skipped step. */
    public static final boolean READY;

    static {
        MethodHandle cursor = null, table = null, duplicate = null, brightnesses = null;
        String why = QuadHooks.foreign;
        try {
            cursor = getter("embeddium$currentExtendedElement", Object.class);
            table = getter("embeddium$vertexFormatExtendedElements", Object[].class);
            duplicate = getter("dupeNextVertex", boolean.class);
            brightnesses = getter("brightnesses", float[].class);
        } catch (Throwable t) {
            if (why == null) why = "Embeddium's or Oculus' part of BufferBuilder is not as expected (" + t + ")";
        }
        if (why == null && ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN) why = "the processor is not little-endian";
        CURSOR = cursor;
        TABLE = table;
        DUPLICATE = duplicate;
        BRIGHTNESSES = brightnesses;
        READY = why == null;
        if (READY) LOGGER.info("Bons and Furious: oculus_entity_quad_direct: entity quads in Oculus' shader layout are written in one go");
        else LOGGER.info("Bons and Furious: oculus_entity_quad_direct steps aside: {}; entity vertices keep the normal path", why);
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious oculus_entity_quad_direct: ready "
                    + READY + ", vertices written directly " + VERTICES.get() + ", quads written as whole cubes " + CUBE_QUADS.get()
                    + ", cubes left to the normal path " + CUBES_LEFT.get() + ", GeckoLib quads written whole " + GEO_QUADS.get()
                    + (SHADOW ? ", vertices and cubes compared " + SHADOW_CHECKS.get() + ", that differ " + SHADOW_MISMATCHES.get() : "")),
                    "Bons and Furious entity quad summary"));
        }
    }

    private EntityQuads() {
    }

    private static MethodHandle getter(String field, Class<?> as) throws ReflectiveOperationException {
        Field f = BufferBuilder.class.getDeclaredField(field);
        f.setAccessible(true);
        return MethodHandles.lookup().unreflectGetter(f).asType(MethodType.methodType(as, BufferBuilder.class));
    }

    /**
     * A builder whose format, mode and current element the caller checked: true when the steps between here and the end of the
     * vertex are exactly Oculus' entity steps. Not a subclass; Oculus extends this batch as an entity batch; Embeddium's
     * cursor is at the format's first element too (after a batch that was given up it is not, and the normal path then writes
     * elsewhere); no strip copy is pending.
     */
    public static boolean ready(BufferBuilder b) {
        if (!READY || !enabled || b.getClass() != BufferBuilder.class) return false;
        IrisExtendedBufferBuilder iris = (IrisExtendedBufferBuilder) b;
        if (!iris.iris$extending() || iris.iris$isTerrain() || iris.iris$injectNormalAndUV1()) return false;
        try {
            return (Object) CURSOR.invokeExact(b) == ((Object[]) TABLE.invokeExact(b))[0] && !(boolean) DUPLICATE.invokeExact(b);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** True while Oculus still replaces the alpha of the next vertices (its separate ambient occlusion of a block quad). */
    public static boolean alphaReplaced(BufferBuilder b) {
        try {
            return (float[]) BRIGHTNESSES.invokeExact(b) != null;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** The four colour bytes as the element path makes them: (byte) (int) (c * 255). */
    public static int color(float r, float g, float b, float a) {
        return (int) (r * 255.0F) & 255 | ((int) (g * 255.0F) & 255) << 8 | ((int) (b * 255.0F) & 255) << 16 | (int) (a * 255.0F) << 24;
    }

    /** Oculus' three ids as three shorts, then two zero bytes. */
    public static long ids() {
        CapturedRenderingState s = CapturedRenderingState.INSTANCE;
        return s.getCurrentRenderedEntity() & 0xFFFFL | (s.getCurrentRenderedBlockEntity() & 0xFFFFL) << 16 | (s.getCurrentRenderedItem() & 0xFFFFL) << 32;
    }

    /** Position to light, and the ids: what a vertex's bytes 0-31 and 36-41 are from the start (42-43 are zeroed). */
    public static void vertex(long p, float x, float y, float z, int color, float u, float v, int overlay, int light, long ids) {
        MemoryUtil.memPutFloat(p, x);
        MemoryUtil.memPutFloat(p + 4, y);
        MemoryUtil.memPutFloat(p + 8, z);
        MemoryUtil.memPutInt(p + 12, color);
        MemoryUtil.memPutFloat(p + 16, u);
        MemoryUtil.memPutFloat(p + 20, v);
        MemoryUtil.memPutInt(p + 24, overlay);
        MemoryUtil.memPutInt(p + 28, light);
        MemoryUtil.memPutLong(p + 36, ids);
    }

    /** The rest of a vertex whose quad is not complete yet: its own normal (3 bytes) and zeros for texture middle and tangent. */
    public static void open(long p, float nx, float ny, float nz) {
        MemoryUtil.memPutShort(p + 32, (short) (BufferVertexConsumer.m_85774_(nx) & 255 | BufferVertexConsumer.m_85774_(ny) << 8));
        MemoryUtil.memPutByte(p + 34, BufferVertexConsumer.m_85774_(nz));
        MemoryUtil.memPutLong(p + 44, 0L);
        MemoryUtil.memPutShort(p + 52, (short) 0);
    }

    /** The position arithmetic of EmfCubes and GeoQuads against the library's own transform, once, on 256 matrices of both kinds, bit for bit. */
    static boolean sameAsJoml() {
        java.util.SplittableRandom r = new java.util.SplittableRandom(0xB0B5);
        for (int i = 0; i < 256; i++) {
            Matrix4f m = new Matrix4f().translation(f(r), f(r), f(r)).rotateXYZ(f(r), f(r), f(r)).scale(f(r), f(r), f(r));
            if ((i & 1) == 1) m = new Matrix4f(f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r), f(r));
            float x = f(r), y = f(r), z = f(r);
            Vector4f v = m.transform(new Vector4f(x, y, z, 1.0F));
            if (Float.floatToRawIntBits(v.x()) != Float.floatToRawIntBits(org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30() * 1.0F))))
                    || Float.floatToRawIntBits(v.y()) != Float.floatToRawIntBits(org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31() * 1.0F))))
                    || Float.floatToRawIntBits(v.z()) != Float.floatToRawIntBits(org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32() * 1.0F))))) return false;
        }
        return true;
    }

    private static float f(java.util.SplittableRandom r) {
        return (float) (r.nextDouble() * 8.0 - 4.0);
    }

    /**
     * The quad at Q has its four vertices: the texture middle, the face normal and the tangent of all four, with the same
     * arithmetic in the same order as Oculus' fillExtendedData (the tangent and the packing by Oculus' own functions).
     */
    public static void close(long q) {
        float x0 = MemoryUtil.memGetFloat(q), y0 = MemoryUtil.memGetFloat(q + 4), z0 = MemoryUtil.memGetFloat(q + 8);
        float u0 = MemoryUtil.memGetFloat(q + 16), v0 = MemoryUtil.memGetFloat(q + 20);
        float x1 = MemoryUtil.memGetFloat(q + 56), y1 = MemoryUtil.memGetFloat(q + 60), z1 = MemoryUtil.memGetFloat(q + 64);
        float u1 = MemoryUtil.memGetFloat(q + 72), v1 = MemoryUtil.memGetFloat(q + 76);
        float x2 = MemoryUtil.memGetFloat(q + 112), y2 = MemoryUtil.memGetFloat(q + 116), z2 = MemoryUtil.memGetFloat(q + 120);
        float u2 = MemoryUtil.memGetFloat(q + 128), v2 = MemoryUtil.memGetFloat(q + 132);
        float dx1 = MemoryUtil.memGetFloat(q + 168) - x1, dy1 = MemoryUtil.memGetFloat(q + 172) - y1, dz1 = MemoryUtil.memGetFloat(q + 176) - z1;
        float midU = 0.0F + u0 + u1 + u2 + MemoryUtil.memGetFloat(q + 184);
        float midV = 0.0F + v0 + v1 + v2 + MemoryUtil.memGetFloat(q + 188);
        long mid = Float.floatToRawIntBits(midU / 4.0F) & 0xFFFFFFFFL | (long) Float.floatToRawIntBits(midV / 4.0F) << 32;
        // the cross product of the two diagonals, normalised unless its length is zero
        float dx0 = x2 - x0, dy0 = y2 - y0, dz0 = z2 - z0;
        float nx = dy0 * dz1 - dz0 * dy1, ny = dz0 * dx1 - dx0 * dz1, nz = dx0 * dy1 - dy0 * dx1;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length != 0.0F) {
            nx /= length;
            ny /= length;
            nz /= length;
        }
        int normal = NormI8.pack(nx, ny, nz, 0.0F);
        int tangent = NormalHelper.computeTangent(nx, ny, nz, x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2);
        MemoryUtil.memPutInt(q + 32, normal);
        MemoryUtil.memPutLong(q + 42, mid);
        MemoryUtil.memPutInt(q + 50, tangent);
        MemoryUtil.memPutInt(q + 88, normal);
        MemoryUtil.memPutLong(q + 98, mid);
        MemoryUtil.memPutInt(q + 106, tangent);
        MemoryUtil.memPutInt(q + 144, normal);
        MemoryUtil.memPutLong(q + 154, mid);
        MemoryUtil.memPutInt(q + 162, tangent);
        MemoryUtil.memPutInt(q + 200, normal);
        MemoryUtil.memPutLong(q + 210, mid);
        MemoryUtil.memPutInt(q + 218, tangent);
    }

    // ---------------------------------------------------------------------------------------------------- shadow probe
    /** Shadow probe, before the normal path: a copy of BYTES bytes at P (the untouched padding must survive in both). */
    public static long shadowCopy(long p, int bytes) {
        long scratch = MemoryUtil.nmemAllocChecked(bytes);
        MemoryUtil.memCopy(p, scratch, bytes);
        return scratch;
    }

    /** Shadow probe, after the normal path wrote the BYTES bytes at P: compare with the scratch copy and free it. */
    public static void shadowCompare(long p, long scratch, int bytes, boolean countersMatch, String what) {
        SHADOW_CHECKS.incrementAndGet();
        int at = -1;
        for (int i = 0; i < bytes && at < 0; i++) if (MemoryUtil.memGetByte(p + i) != MemoryUtil.memGetByte(scratch + i)) at = i;
        if ((at >= 0 || !countersMatch) && SHADOW_MISMATCHES.incrementAndGet() <= 20) {
            LOGGER.warn("Bons and Furious: oculus_entity_quad_direct SHADOW: {}: {}", what, at < 0 ? "the builder's counters differ"
                    : "byte " + at % STRIDE + " of vertex " + at / STRIDE + " differs (normal path " + MemoryUtil.memGetByte(p + at) + ", direct "
                            + MemoryUtil.memGetByte(scratch + at) + ")");
        }
        MemoryUtil.nmemFree(scratch);
    }
}
