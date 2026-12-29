package bons.furious.patch.vanilla_poi_range;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.mixinducks.world.OfLevel;

/**
 * vanilla_poi_search_bounds next to Valkyrien Skies: which columns belong to a ship, and which blocks of that ship can be
 * within reach of the search. The blocks of a ship lie in the shipyard, far away; the ship's matrix takes them to the place
 * where the ship is. A ball of radius d around the position is, seen from the ship, an ellipsoid around the position taken
 * back through the matrix; its extent along an axis is d times the length of that row of the inverse matrix. One block is
 * added on every side, far more than the rounding of a double at these numbers (a block is 1e-8 off at worst).
 *
 * Everything of Valkyrien Skies is named in Link only, which is not loaded without it.
 */
abstract class ShipBall {
    private static final boolean PRESENT = present();

    /** null when Valkyrien Skies is not there, did not replace the search, or does not know this world yet. */
    static ShipBall of(PoiManager manager, BlockPos pos, int distance) {
        return PRESENT ? Link.of(manager, pos, distance) : null;
    }

    private static boolean present() {
        try {
            Class.forName("org.valkyrienskies.mod.mixinducks.world.OfLevel", false, ShipBall.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** The ship a chunk belongs to, or null: a chunk of the world. */
    abstract Object shipAt(int chunkX, int chunkZ);

    /** The ship's own blocks that can be in reach: lowest and highest x, y, z; null when that cannot be told. */
    abstract double[] reach(Object ship);

    /** Where the search compares this record: its place in the world. */
    abstract double[] inWorld(BlockPos pos);

    /** lowest x, highest x, lowest y, highest y, lowest z, highest z of the ball seen through the inverse of the matrix; null if it has none */
    static double[] reach(Matrix4dc shipToWorld, double x, double y, double z, double distance) {
        Matrix4d back = shipToWorld.invert(new Matrix4d());
        Vector3d c = back.transformPosition(new Vector3d(x, y, z));
        double rx = distance * Math.sqrt(back.m00() * back.m00() + back.m10() * back.m10() + back.m20() * back.m20()) + 1;
        double ry = distance * Math.sqrt(back.m01() * back.m01() + back.m11() * back.m11() + back.m21() * back.m21()) + 1;
        double rz = distance * Math.sqrt(back.m02() * back.m02() + back.m12() * back.m12() + back.m22() * back.m22()) + 1;
        // the way there again: a matrix that cannot be turned back exactly enough (or holds NaN) is not used
        Vector3d again = shipToWorld.transformPosition(new Vector3d(c));
        if (!(Math.abs(again.x - x) + Math.abs(again.y - y) + Math.abs(again.z - z) < 1e-3) || !(rx + ry + rz < 1e6)) return null;
        return new double[] {c.x - rx, c.x + rx, c.y - ry, c.y + ry, c.z - rz, c.z + rz};
    }

    private static final class Link extends ShipBall {
        private final Level level;
        private final BlockPos pos;
        private final int distance;
        private Matrix4dc last;
        private double[] lastReach;

        private Link(Level level, BlockPos pos, int distance) {
            this.level = level;
            this.pos = pos;
            this.distance = distance;
        }

        static ShipBall of(PoiManager manager, BlockPos pos, int distance) {
            Object search = manager;                                    // Valkyrien Skies' mixin makes the PoiManager an OfLevel
            Level level = search instanceof OfLevel of ? of.getLevel() : null;
            return level == null ? null : new Link(level, pos, distance);
        }

        @Override
        Object shipAt(int chunkX, int chunkZ) {
            return VSGameUtilsKt.getShipManagingPos(this.level, chunkX, chunkZ);
        }

        @Override
        double[] reach(Object ship) {
            Matrix4dc now = ((Ship) ship).getShipToWorld();
            if (now != this.last) {
                this.lastReach = reach(now, this.pos.m_123341_(), this.pos.m_123342_(), this.pos.m_123343_(), this.distance);
                this.last = now;
            }
            return this.lastReach;
        }

        @Override
        double[] inWorld(BlockPos p) {
            Vec3 at = VSGameUtilsKt.toWorldCoordinates(this.level, new Vec3(p.m_123341_(), p.m_123342_(), p.m_123343_()));
            return new double[] {at.f_82479_, at.f_82480_, at.f_82481_};
        }
    }
}