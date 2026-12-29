package bons.furious.patch.distanthorizons_chunk_lod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.Arrays;

/**
 * Bons and Furious switch distanthorizons_section_update_changed_columns (Distant Horizons 3.3.3, LGPL-3.0; both sides). No Distant Horizons code is
 * carried. One object per section of the distant view (64 x 64 columns), made the first time the section is searched for hidden blocks.
 *
 * Each changed chunk is merged into its section, and after every merge Distant Horizons does two things for the whole section. It leaves out blocks that
 * nobody can see, by comparing each column with its four neighbours. What that finds depends on these five columns only, so a column where none of the
 * five changed since it was last looked at, and where nothing was found then, is not looked at again: a chunk changes 256 of the 4,096 columns.
 * Every way in which a column of a section is written is noted here (SectionUpdateMixin, SkyLightResetMixin).
 *
 * And it numbers the kinds of blocks and biomes again, to drop those no longer used, by looking up the pair of every single data point. Here a pair is
 * looked up the first time its old number appears. The numbers are given out in the same order, so they are the same.
 *
 * Ported to 1.21.1: nothing differs here, Distant Horizons' sections are the same code as in its Forge build.
 */
public final class SectionNotes {
    public static final Answers ANSWERS = new Answers("distanthorizons_section_update_changed_columns", "dhSectionNotes", true);

    /** A section that keeps such notes (SectionUpdateMixin puts it on FullDataSourceV2). */
    public interface Keeper {
        SectionNotes bonsAndFurious$notes();

        void bonsAndFurious$keep(SectionNotes notes);
    }

    /** One bit per column (x << 6 | z): written since the last search; shrunk by the search that is running. */
    private final long[] written = new long[64], shrunk = new long[64];
    private boolean everything = true, searching;
    private int looked, skipped;

    private boolean has(int column) {
        return ((this.written[column >> 6] | this.shrunk[column >> 6]) >>> column & 1L) != 0;
    }

    public void write(int column) {
        this.written[column >> 6] |= 1L << column;
    }

    /** Columns were written in a way that is not followed one by one. */
    public static void forget(FullDataSourceV2 section) {
        SectionNotes notes = ((Keeper) section).bonsAndFurious$notes();
        if (notes != null) notes.everything = true;
    }

    /** In place of FullDataOcclusionCuller.cullHiddenDatapointsInColumn(section, x, z), which Distant Horizons asks for each column with more than one point. */
    public static void search(FullDataSourceV2 section, int x, int z, Operation<Void> original) {
        if (!ANSWERS.on()) {
            original.call(section, x, z);
            return;
        }
        SectionNotes notes = ((Keeper) section).bonsAndFurious$notes();
        if (notes == null) ((Keeper) section).bonsAndFurious$keep(notes = new SectionNotes());
        notes.searching = true;
        int i = x << 6 | z;
        boolean needed = notes.everything || notes.has(i) || x > 0 && notes.has(i - 64) || x < 63 && notes.has(i + 64) || z > 0 && notes.has(i - 1) || z < 63 && notes.has(i + 1);
        if (!needed && !Answers.VERIFY) {
            notes.skipped++;
            return;
        }
        LongArrayList column = section.getColumnAtRelPos(x, z);
        int size = column.size();
        try {
            original.call(section, x, z);
        } catch (Throwable t) {                         // the search ends here, perhaps in the middle of this column: the next one looks at all of them
            notes.searching = false;
            notes.everything = true;
            throw t;
        }
        boolean less = column.size() != size;
        if (needed) {
            notes.looked++;
        } else {
            ANSWERS.compared.increment();
            if (less) ANSWERS.differs("hidden blocks in a column that would not have been looked at, section " + section);
        }
        if (less) notes.shrunk[i >> 6] |= 1L << i;
    }

    /** The search has gone through the whole section. */
    public static void searched(FullDataSourceV2 section) {
        SectionNotes notes = ((Keeper) section).bonsAndFurious$notes();
        if (notes == null || !notes.searching) return;
        System.arraycopy(notes.shrunk, 0, notes.written, 0, 64);
        Arrays.fill(notes.shrunk, 0L);
        notes.everything = false;
        notes.searching = false;
        ANSWERS.used.add(notes.skipped);
        ANSWERS.left.add(notes.looked);
        notes.skipped = notes.looked = 0;
    }

    /** In place of FullDataSourceV2.removeUnusedIdsAndRemap; false = the original is to run. */
    public static boolean renumber(FullDataSourceV2 section, ThreadLocal<FullDataPointIdMap> spare) {
        if (!ANSWERS.on()) return false;
        FullDataPointIdMap map = section.mapping, fresh = spare.get();
        int[] expected = Answers.VERIFY ? expected(section) : null;
        FullDataPointIdMap kept = Answers.VERIFY ? copy(map) : null;
        fresh.clear(section.getPos());
        int[] now = new int[map.size()];
        Arrays.fill(now, -1);
        boolean same = true;
        for (LongArrayList column : section.dataPoints) {
            long[] p = column.elements();
            for (int i = 0, n = column.size(); i < n; i++) {
                int old = (int) (p[i] & 0x7FFFFFFFL);
                if (old >= now.length) map.getBiomeWrapper(old);                 // throws as in the original
                if (now[old] < 0) {
                    now[old] = fresh.addIfNotPresentAndGetId(map.getBiomeWrapper(old), map.getBlockStateWrapper(old));
                    same &= now[old] == old;
                }
            }
        }
        map.clear(section.getPos());
        map.addAll(fresh);
        if (!same) {
            SectionNotes notes = ((Keeper) section).bonsAndFurious$notes();
            for (int c = 0; c < section.dataPoints.length; c++) {
                LongArrayList column = section.dataPoints[c];
                long[] p = column.elements();
                int n = column.size();
                boolean none = n == 1 && p[0] == 0L;
                for (int i = 0; i < n; i++) p[i] = p[i] & 0xFFFFFFFF80000000L | now[(int) (p[i] & 0x7FFFFFFFL)];
                if (notes != null && n == 1 && none != (p[0] == 0L)) notes.write(c);     // a column with a single 0 counts as "no data" for its neighbours
            }
        }
        if (expected != null) check(section, expected, kept);
        return true;
    }

    /** Verify runs: the numbers as the original gives them out, one look-up per data point. */
    private static int[] expected(FullDataSourceV2 section) {
        FullDataPointIdMap fresh = new FullDataPointIdMap(section.getPos());
        int count = 0;
        for (LongArrayList column : section.dataPoints) count += column.size();
        int[] out = new int[count];
        count = 0;
        for (LongArrayList column : section.dataPoints) {
            for (int i = 0; i < column.size(); i++) {
                int old = (int) (column.getLong(i) & 0x7FFFFFFFL);
                if (old >= section.mapping.size()) return null;
                out[count++] = fresh.addIfNotPresentAndGetId(section.mapping.getBiomeWrapper(old), section.mapping.getBlockStateWrapper(old));
            }
        }
        return out;
    }

    private static FullDataPointIdMap copy(FullDataPointIdMap map) {
        FullDataPointIdMap copy = new FullDataPointIdMap(map.getPos());
        copy.addAll(map);
        return copy;
    }

    private static void check(FullDataSourceV2 section, int[] expected, FullDataPointIdMap before) {
        ANSWERS.compared.increment();
        int count = 0, highest = -1;
        for (LongArrayList column : section.dataPoints) {
            for (int i = 0; i < column.size(); i++) {
                int id = (int) (column.getLong(i) & 0x7FFFFFFFL);
                highest = Math.max(highest, id);
                if (id != expected[count++]) {
                    ANSWERS.differs("number " + id + " instead of " + expected[count - 1] + ", section " + section);
                    return;
                }
            }
        }
        if (section.mapping.size() != highest + 1 || section.mapping.size() > before.size()) ANSWERS.differs("the size of the list, section " + section);
    }
}
