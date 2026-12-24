package bons.furious.patch.oculus_entity_quad;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoVertex;

/**
 * Bons and Furious switch geckolib_quad_direct (GeckoLib 4.8.4 with Oculus 1.8.0 + Embeddium 0.3.31, client only). Helper of
 * bons.furious.mixin.oculus_entity_quad.GeoQuadMixin: one quad of a GeckoLib model written into an entity BufferBuilder as a
 * whole.
 *
 * GeckoLib transforms each corner with the pose (Matrix4f.transform on a vector with w = 1) and calls vertex(14 values) with
 * the bone's normal. In Oculus' entity layout that normal does not survive: the finished quad gets the normal computed from
 * its corners. So here: one look at the builder, four positions with the same JOML arithmetic (EntityQuads.sameAsJoml checks
 * it once), the same colour, texture, overlay and light bytes, EntityQuads.close, and the builder advanced once.
 */
public final class GeoQuads {
    /** Runtime switch; -Dbons_and_furious.geckolibQuadDirect=false also turns it off (the loop over the corners then runs). */
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.geckolibQuadDirect", "true"));
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    /** What write() returns for a quad it has written: no corners are left to draw. */
    private static final GeoVertex[] WRITTEN = new GeoVertex[0];
    private static final boolean READY;

    static {
        String why = !EntityQuadTarget.class.isAssignableFrom(BufferBuilder.class) ? "oculus_entity_quad_direct is not applied"
                : !EntityQuads.READY ? "oculus_entity_quad_direct steps aside"
                : !EntityQuads.sameAsJoml() ? "this JOML build transforms a vector differently" : null;
        READY = why == null;
        if (READY) LOGGER.info("Bons and Furious: geckolib_quad_direct: GeckoLib's quads are written as a whole in Oculus' shader layout");
        else LOGGER.info("Bons and Furious: geckolib_quad_direct steps aside: {}", why);
    }

    private GeoQuads() {
    }

    /** The corners still to be drawn one by one: none when the quad was written, all of them when nothing was written. */
    public static GeoVertex[] write(GeoVertex[] corners, Matrix4f m, Vector3f normal, VertexConsumer buffer, int light, int overlay,
                                    float red, float green, float blue, float alpha) {
        if (!READY || !enabled || buffer == null || buffer.getClass() != BufferBuilder.class || corners == null || corners.length != 4
                || m == null || normal == null) return corners;
        for (GeoVertex corner : corners) if (corner == null || corner.position() == null) return corners;
        EntityQuadTarget builder = (EntityQuadTarget) buffer;
        long start = builder.bons$reserveQuads(1);
        if (start == 0L) return corners;
        long p = EntityQuads.SHADOW ? EntityQuads.shadowCopy(start, EntityQuads.QUAD) : start;
        float m00 = m.m00(), m10 = m.m10(), m20 = m.m20(), m30 = m.m30() * 1.0F;
        float m01 = m.m01(), m11 = m.m11(), m21 = m.m21(), m31 = m.m31() * 1.0F;
        float m02 = m.m02(), m12 = m.m12(), m22 = m.m22(), m32 = m.m32() * 1.0F;
        int color = EntityQuads.color(red, green, blue, alpha);
        long ids = EntityQuads.ids();
        for (int k = 0; k < 4; k++) {
            GeoVertex corner = corners[k];
            Vector3f at = corner.position();
            float x = at.x(), y = at.y(), z = at.z();
            EntityQuads.vertex(p + k * EntityQuads.STRIDE,
                    Math.fma(m00, x, Math.fma(m10, y, Math.fma(m20, z, m30))),
                    Math.fma(m01, x, Math.fma(m11, y, Math.fma(m21, z, m31))),
                    Math.fma(m02, x, Math.fma(m12, y, Math.fma(m22, z, m32))),
                    color, corner.texU(), corner.texV(), overlay, light, ids);
        }
        EntityQuads.close(p);
        if (EntityQuads.METRICS) EntityQuads.GEO_QUADS.incrementAndGet();
        if (!EntityQuads.SHADOW) {
            builder.bons$commitQuads(1);
            return WRITTEN;
        }
        // shadow probe: the quad went into a copy; GeckoLib's own steps write the buffer; compared
        for (GeoVertex corner : corners) {
            Vector4f at = m.transform(new Vector4f(corner.position().x(), corner.position().y(), corner.position().z(), 1.0F));
            buffer.m_5954_(at.x(), at.y(), at.z(), red, green, blue, alpha, corner.texU(), corner.texV(), overlay, light, normal.x(), normal.y(), normal.z());
        }
        EntityQuads.shadowCompare(start, p, EntityQuads.QUAD, builder.bons$reserveQuads(0) == start + EntityQuads.QUAD, "GeckoLib quad");
        return WRITTEN;
    }
}
