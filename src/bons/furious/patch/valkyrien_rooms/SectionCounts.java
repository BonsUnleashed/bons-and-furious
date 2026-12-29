package bons.furious.patch.valkyrien_rooms;

import java.util.Arrays;

/**
 * How many blocks of the graph's kind every cube of a 16 x 16 x 16 section holds, for all cubes of 1, 2, 4, 8 and 16 blocks,
 * from one pass over the section. DU counts all 4,096 blocks again for every cube it looks at.
 * Order of the blocks as in DU: x + z * 16 + y * 256.
 */
public final class SectionCounts {
    private final int[][] levels = {new int[4096], new int[512], new int[64], new int[8], new int[1]};
    private int[] of;

    /** kind: DU.f, 1 for solid blocks, 0 for air and fluids. */
    public void begin(int[] blocks, int kind) {
        if (blocks.length != 4096) return;
        int[] one = this.levels[0];
        for (int i = 0; i < 4096; i++) one[i] = counts(blocks[i], kind) ? 1 : 0;
        for (int l = 1, w = 16; l < 5; l++, w >>= 1) {
            int[] small = this.levels[l - 1], big = this.levels[l];
            int h = w >> 1;
            Arrays.fill(big, 0);
            for (int y = 0, i = 0; y < w; y++) {
                for (int z = 0; z < w; z++) {
                    int row = ((y >> 1) * h + (z >> 1)) * h;
                    for (int x = 0; x < w; x++) big[row + (x >> 1)] += small[i++];
                }
            }
        }
        this.of = blocks;
    }

    public void end() {
        this.of = null;
    }

    private static boolean counts(int block, int kind) {
        return kind == 1 && block > 0 || kind == 0 && (block == 0 || block == 3 || block == 2);
    }

    /** -1: not one of these cubes, the original counts. */
    public int count(int[] blocks, int sectionX, int sectionY, int sectionZ, int x, int y, int z, int size) {
        if (blocks != this.of || blocks == null) return -1;
        x -= sectionX << 4;
        y -= sectionY << 4;
        z -= sectionZ << 4;
        if (size < 1 || size > 16 || (size & size - 1) != 0 || ((x | y | z) & ~15) != 0 || ((x | y | z) & size - 1) != 0) return -1;
        int l = Integer.numberOfTrailingZeros(size), w = 4 - l;
        return this.levels[l][((y >> l) << w | z >> l) << w | x >> l];
    }

    /** DU's own count, for the check. */
    public static int slow(int[] blocks, int kind, int sectionX, int sectionY, int sectionZ, int x, int y, int z, int size) {
        int n = 0;
        for (int i = 0; i < blocks.length; i++) {
            int bx = (i & 15) + (sectionX << 4), bz = (i >> 4 & 15) + (sectionZ << 4), by = (i >> 8 & 15) + (sectionY << 4);
            if (bx < x || bx >= x + size || by < y || by >= y + size || bz < z || bz >= z + size) continue;
            if (counts(blocks[i], kind)) n++;
        }
        return n;
    }
}
