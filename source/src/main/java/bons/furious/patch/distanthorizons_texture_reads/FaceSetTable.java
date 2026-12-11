package bons.furious.patch.distanthorizons_texture_reads;

import java.util.List;

/**
 * Bons and Furious switch distanthorizons_texture_registry_reads (Distant Horizons 3.3.3 for Minecraft 1.21.1, ported from the Forge
 * switch for 3.3.2; client): a copy of
 * BlockTextureRegistry's list of face sets (index = set id, value = the short[6] Distant Horizons stored) that can be read
 * without Distant Horizons' monitor. It only grows: a slot is written before the count that makes it readable (a volatile
 * write), so a reader that sees {@code setId < count} sees the slot. A table is never changed otherwise; when it is full, or
 * after the registry was cleared, a new table replaces it (the registry publishes the reference through a volatile field) and
 * readers that still hold the old one keep reading a table that was true when they took it.
 */
public final class FaceSetTable {
    private final short[][] slots;
    private volatile int count;

    private FaceSetTable(int capacity) {
        this.slots = new short[capacity][];
    }

    /** A table holding the list's sets, with room for more. The caller is the registry's constructor or holds its monitor. */
    public static FaceSetTable copyOf(List<short[]> list) {
        int n = list.size();
        int capacity = 64;
        while (capacity <= n) capacity <<= 1;
        FaceSetTable table = new FaceSetTable(capacity);
        for (int i = 0; i < n; i++) table.slots[i] = list.get(i);
        table.count = n;
        return table;
    }

    /** The caller holds the registry's monitor and has just appended to the list: the table to publish. */
    public FaceSetTable after(List<short[]> list) {
        int n = list.size(), old = this.count;
        if (n == old + 1 && n <= this.slots.length && old > 0 && list.get(old - 1) == this.slots[old - 1]) {
            this.slots[old] = list.get(old);
            this.count = n;                 // volatile: the slot becomes readable
            return this;
        }
        return copyOf(list);                // full, or anything other than one appended set: a new table from the list
    }

    /** The set of this id, or null when the table does not hold it. The caller has checked {@code setId > 0}. */
    public short[] get(int setId) {
        return setId < this.count ? this.slots[setId] : null;
    }

    public int count() {
        return this.count;
    }
}
