package bons.furious.patch.valkyrien_rooms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import org.joml.Vector3i;
import org.valkyrienskies.core.api.world.connectivity.SparseVoxelPosition;
import org.valkyrienskies.core.util.datastructures.SparseVoxelOpenHashMap;

/**
 * The cubes of one section in the order in which DU meets them when it unloads the section: DU asks for every one of the
 * 4,096 blocks, x outside, then y, then z, and meets a cube first at its lowest corner.
 */
public final class SectionScan {
    private static final SparseVoxelPosition[] NONE = {};
    private static final Comparator<SparseVoxelPosition> ORDER = (a, b) -> a.x != b.x ? Integer.compare(a.x, b.x) : a.y != b.y ? Integer.compare(a.y, b.y) : Integer.compare(a.z, b.z);

    private SectionScan() {
    }

    /** x, y, z: the lowest block of the section. null: something in the list the block-by-block way would treat differently. */
    public static SparseVoxelPosition[] cubes(SparseVoxelOpenHashMap<?> graph, int x, int y, int z) {
        if (((x | y | z) & 15) != 0) return null;
        HashSet<SparseVoxelPosition> cubes = graph.getChunkIndex().get(new Vector3i(x >> 4, y >> 4, z >> 4));
        if (cubes == null || cubes.isEmpty()) return NONE;
        SparseVoxelPosition[] all = cubes.toArray(NONE);
        SparseVoxelPosition probe = new SparseVoxelPosition(0, 0, 0, 1L);
        for (SparseVoxelPosition c : all) {
            long size = c.getExtent();
            if (size < 1 || size > 16 || (size & size - 1) != 0 || ((c.x | c.y | c.z) & (int) size - 1) != 0) return null;
            if (c.x >> 4 != x >> 4 || c.y >> 4 != y >> 4 || c.z >> 4 != z >> 4) return null;
            // no cube inside another one, and every cube is found where its number says it is
            for (int s = 1; s <= 16; s <<= 1) {
                probe.set(c.x & -s, c.y & -s, c.z & -s);
                probe.modExtent(s);
                if (cubes.contains(probe) != (s == size)) return null;
            }
        }
        Arrays.sort(all, ORDER);
        return all;
    }

    /** The same list the way DU finds it; null: equal. */
    public static String check(SparseVoxelOpenHashMap<?> graph, int x, int y, int z, SparseVoxelPosition[] mine) {
        List<SparseVoxelPosition> met = new ArrayList<>();
        HashSet<SparseVoxelPosition> seen = new HashSet<>();
        for (int i = x; i < x + 16; i++) {
            for (int j = y; j < y + 16; j++) {
                for (int k = z; k < z + 16; k++) {
                    SparseVoxelPosition c = graph.findContainingVoxel(i, j, k);
                    if (c != null && seen.add(c)) met.add(c);
                }
            }
        }
        return met.equals(Arrays.asList(mine)) ? null : "section " + (x >> 4) + " " + (y >> 4) + " " + (z >> 4) + ": " + met.size() + " cubes / " + mine.length;
    }
}
