package bons.furious.patch.oculus_entity_quad;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.minecraft.client.model.geom.ModelPart;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * Bons and Furious switch emf_cube_quad_direct (Entity Model Features 3.2.4 with Oculus 1.8.0 + Embeddium 0.3.31, client
 * only). Helper of bons.furious.mixin.oculus_entity_quad.EmfCubeQuadMixin: one of Entity Model Features' custom model cubes
 * written into an entity BufferBuilder as a whole.
 *
 * What EMFCube.compile does per cube: per side the normal through the normal matrix, per corner position / 16 through the
 * pose, then vertex(14 values). In Oculus' entity layout the side's normal does not survive: the finished quad gets the normal
 * computed from its corners. So a cube here is: 24 positions with the same JOML arithmetic (Vector4f.mul: the affine and the
 * general form compute x, y and z the same way), the same colour, texture, overlay and light bytes, and EntityQuads.close per
 * side. The builder is asked once for all six sides (EntityQuadTarget.bons$reserveQuads) and advanced once.
 */
public final class EmfCubes {
    /** Runtime switch; -Dbons_and_furious.emfCubeQuadDirect=false also turns it off (Entity Model Features' own loop then runs). */
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.emfCubeQuadDirect", "true"));
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    private static final MethodHandle SIDES, CORNERS, NORMAL, POSITION, U, V;
    private static final Class<?> EMF_CUBE;
    private static final boolean READY;

    static {
        MethodHandle sides = null, corners = null, normal = null, position = null, u = null, v = null;
        Class<?> cube = null;
        String why = null;
        try {
            cube = Class.forName("traben.entity_model_features.models.parts.EMFModelPartCustom$EMFCube", false, EmfCubes.class.getClassLoader());
            sides = getter(ModelPart.Cube.class, "f_104341_", Object[].class, ModelPart.Cube.class);
            Class<?> side = ModelPart.Cube.class.getDeclaredField("f_104341_").getType().getComponentType();
            corners = getter(side, "f_104359_", Object[].class, Object.class);
            normal = getter(side, "f_104360_", Vector3f.class, Object.class);
            Class<?> corner = side.getDeclaredField("f_104359_").getType().getComponentType();
            position = getter(corner, "f_104371_", Vector3f.class, Object.class);
            u = getter(corner, "f_104372_", float.class, Object.class);
            v = getter(corner, "f_104373_", float.class, Object.class);
            if (!EntityQuadTarget.class.isAssignableFrom(BufferBuilder.class)) why = "oculus_entity_quad_direct is not applied";
            else if (!EntityQuads.READY) why = "oculus_entity_quad_direct steps aside";
            else if (!EntityQuads.sameAsJoml()) why = "this JOML build transforms a vector differently";
        } catch (Throwable t) {
            why = t.toString();
        }
        SIDES = sides;
        CORNERS = corners;
        NORMAL = normal;
        POSITION = position;
        U = u;
        V = v;
        EMF_CUBE = cube;
        READY = why == null;
        if (READY) LOGGER.info("Bons and Furious: emf_cube_quad_direct: Entity Model Features' cubes are written as a whole in Oculus' shader layout");
        else LOGGER.info("Bons and Furious: emf_cube_quad_direct steps aside: {}", why);
    }

    private EmfCubes() {
    }

    private static MethodHandle getter(Class<?> owner, String field, Class<?> as, Class<?> of) throws ReflectiveOperationException {
        Field f = owner.getDeclaredField(field);
        f.setAccessible(true);
        return MethodHandles.lookup().unreflectGetter(f).asType(MethodType.methodType(as, of));
    }

    /** True when the cube was written; false when nothing was written (its own compile runs as before). */
    public static boolean write(ModelPart.Cube cube, PoseStack.Pose pose, BufferBuilder builder, int light, int overlay,
                                float red, float green, float blue, float alpha) {
        if (!READY || !enabled || cube == null || cube.getClass() != EMF_CUBE) return false;
        try {
            Object[] sides = (Object[]) SIDES.invokeExact(cube);
            int n = sides.length;
            if (n == 0 || n > 64) return false;
            for (Object side : sides) if (side == null || ((Object[]) CORNERS.invokeExact(side)).length != 4) return false;
            long start = ((EntityQuadTarget) builder).bons$reserveQuads(n);
            if (start == 0L) {
                if (EntityQuads.METRICS) EntityQuads.CUBES_LEFT.incrementAndGet();
                return false;
            }
            if (EntityQuads.SHADOW) return shadow(cube, sides, pose, builder, start, light, overlay, red, green, blue, alpha);
            if (!sides(sides, pose.m_252922_(), start, EntityQuads.color(red, green, blue, alpha), overlay, light)) return false;
            if (EntityQuads.METRICS) EntityQuads.CUBE_QUADS.addAndGet(n);
            ((EntityQuadTarget) builder).bons$commitQuads(n);
            return true;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** Shadow probe: the cube goes into a copy, Entity Model Features' own loop into the buffer; compared. */
    private static boolean shadow(ModelPart.Cube cube, Object[] sides, PoseStack.Pose pose, BufferBuilder builder, long start, int light, int overlay,
                                  float red, float green, float blue, float alpha) throws Throwable {
        int bytes = sides.length * EntityQuads.QUAD;
        long scratch = EntityQuads.shadowCopy(start, bytes);
        if (!sides(sides, pose.m_252922_(), scratch, EntityQuads.color(red, green, blue, alpha), overlay, light)) {
            MemoryUtil.nmemFree(scratch);
            return false;
        }
        cube.m_171332_(pose, builder, light, overlay, red, green, blue, alpha);
        EntityQuads.shadowCompare(start, scratch, bytes, ((EntityQuadTarget) builder).bons$reserveQuads(0) == start + bytes, "cube");
        EntityQuads.CUBE_QUADS.addAndGet(sides.length);
        return true;
    }

    /** Writes the sides from P on; false for a side the loop of compile would treat differently (nothing is committed then). */
    private static boolean sides(Object[] sides, Matrix4f m, long p, int color, int overlay, int light) throws Throwable {
        float m00 = m.m00(), m10 = m.m10(), m20 = m.m20(), m30 = m.m30() * 1.0F;
        float m01 = m.m01(), m11 = m.m11(), m21 = m.m21(), m31 = m.m31() * 1.0F;
        float m02 = m.m02(), m12 = m.m12(), m22 = m.m22(), m32 = m.m32() * 1.0F;
        long ids = EntityQuads.ids();
        for (Object side : sides) {
            if ((Vector3f) NORMAL.invokeExact(side) == null) return false;
            Object[] corners = (Object[]) CORNERS.invokeExact(side);
            for (int k = 0; k < 4; k++) {
                Object corner = corners[k];
                if (corner == null) return false;
                Vector3f at = (Vector3f) POSITION.invokeExact(corner);
                if (at == null) return false;
                float x = at.x() / 16.0F, y = at.y() / 16.0F, z = at.z() / 16.0F;
                EntityQuads.vertex(p + k * EntityQuads.STRIDE,
                        Math.fma(m00, x, Math.fma(m10, y, Math.fma(m20, z, m30))),
                        Math.fma(m01, x, Math.fma(m11, y, Math.fma(m21, z, m31))),
                        Math.fma(m02, x, Math.fma(m12, y, Math.fma(m22, z, m32))),
                        color, (float) U.invokeExact(corner), (float) V.invokeExact(corner), overlay, light, ids);
            }
            EntityQuads.close(p);
            p += EntityQuads.QUAD;
        }
        return true;
    }
}
