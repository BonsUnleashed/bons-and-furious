package bons.furious.patch.vanilla_light_sections;

import it.unimi.dsi.fastutil.longs.Long2ObjectFunction;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.LongFunction;
import net.minecraft.world.level.chunk.DataLayer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch vanilla_light_section_copies (Minecraft 1.21.1; both sides; since 1.1.5), part 1 of 2: the list of
 * light sections of a dimension.
 *
 * What the game does. The light engine works on one map (section -> 2,048 bytes of light) and lets everything else read a
 * copy. After every batch of light changes the whole map is copied (LayerLightSectionStorage.swapSectionMap,
 * DataLayerStorageMap.copy), although a batch changes a few sections. The map has an entry for every loaded section: about
 * 57,000 on a client with a view distance of 20 chunks in a world 832 blocks high, 1.5 MB per copy.
 *
 * What this does. The same map, kept as a table of columns: 128 rows by chunk x, 128 places by chunk z, each with the column
 * that belongs there (several with the same place follow each other in a chain), each column with its sections by height. A
 * copy shares all rows and columns with the original. Whoever writes first copies the row and the column it writes to;
 * what a copy shares is never written again. So a copy costs the table of rows, and a batch the rows and columns it changes.
 *
 * Threads are as before: the light thread alone writes and copies, all others read a finished copy they get through the
 * storage's volatile field.
 *
 * It is a Long2ObjectOpenHashMap because the game's field has that type; none of the parent's own storage is used. Everything
 * the game or a mod can call is answered from the table; the views (keySet, values, entry set) are finished copies that
 * refuse changes. A section with the value null counts as absent (the game never stores one).
 *
 * Ported to 1.21.1: nothing differs here, the light engine's maps are the same code as in Minecraft 1.20.1.
 */
public final class LightSections extends Long2ObjectOpenHashMap<DataLayer> {
    static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "vanilla_light_section_copies";
    /** not final: a harness compares both ways in one run */
    static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.lightSectionCopies", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.lightSectionCopies.verify");
    private static volatile boolean announced;

    static final int SIDE = 128;

    /** One column of sections; next: another column with the same place in the table. */
    private static final class Column {
        final long column;
        Object owner;
        int low, count;
        DataLayer[] sections;
        Column next;

        Column(long column, int low, int count, DataLayer[] sections, Column next, Object owner) {
            this.column = column;
            this.low = low;
            this.count = count;
            this.sections = sections;
            this.next = next;
            this.owner = owner;
        }
    }

    private final Column[][] rows;
    /** rows that no copy shares; null: none of them */
    private boolean[] ownRows;
    /** marks the columns that no copy shares; a new one after every copy */
    private Object owner;
    private int count;
    /** verification runs only: the map as the game would have it */
    private Long2ObjectOpenHashMap<DataLayer> check;

    private LightSections(Column[][] rows, int count) {
        super(0);
        this.rows = rows;
        this.count = count;
    }

    /** The map for a light storage: a table with the same content, or the map itself while switched off. */
    public static Long2ObjectOpenHashMap<DataLayer> of(Long2ObjectOpenHashMap<DataLayer> map) {
        if (!enabled || map == null || map.getClass() != Long2ObjectOpenHashMap.class || map.defaultReturnValue() != null) return map;
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} applies (light engines copy only the columns they changed){}", KEY, VERIFY ? " - verification on" : "");
        }
        LightSections r = new LightSections(new Column[SIDE][], 0);
        if (VERIFY) r.check = new Long2ObjectOpenHashMap<>();
        for (Long2ObjectMap.Entry<DataLayer> e : map.long2ObjectEntrySet()) r.put(e.getLongKey(), e.getValue());
        return r;
    }

    /* section key: x in bits 42-63, z in bits 20-41, y in bits 0-19, all signed */
    /**
     * Row and place of a column in the table, as one number. Inside an area of 256 x 256 chunks they follow the chunk's position, so
     * that neighbours never share a place. Every such area is shifted by a number of its own: mods that keep things apart from the
     * world do so in far areas of such a size, and without the shift all of those would lie on the same few places.
     */
    static int spot(long key) {
        int area = ((int) (key >> 50) * 31 + (int) (key << 22 >> 50)) * 0x9E3779B1 >>> 18;
        return ((int) (key >>> 42) & SIDE - 1) * SIDE + ((int) (key >>> 20) & SIDE - 1) ^ area;
    }

    private static int height(long key) {
        return (int) (key << 44 >> 44);
    }

    private Column find(long key) {
        int spot = spot(key);
        Column[] row = this.rows[spot / SIDE];
        if (row == null) return null;
        long column = key >>> 20;
        Column c = row[spot % SIDE];
        while (c != null && c.column != column) c = c.next;
        return c;
    }

    private DataLayer look(long key) {
        Column c = this.find(key);
        if (c == null) return null;
        int i = height(key) - c.low;
        return i >= 0 && i < c.sections.length ? c.sections[i] : null;
    }

    @Override
    public DataLayer get(long key) {
        DataLayer r = this.look(key);
        if (VERIFY && this.check != null) LightCheck.get(this.check, key, r);
        return r;
    }

    @Override
    public boolean containsKey(long key) {
        return this.get(key) != null;
    }

    /** The row, not shared with any copy. */
    private Column[] ownRow(int x) {
        if (this.ownRows == null) this.ownRows = new boolean[SIDE];
        if (this.owner == null) this.owner = new Object();
        Column[] row = this.rows[x];
        if (this.ownRows[x]) return row;
        row = row == null ? new Column[SIDE] : row.clone();
        this.ownRows[x] = true;
        return this.rows[x] = row;
    }

    /** The column of a key, not shared with any copy; those before it in the chain are copied too, as they point to it. */
    private Column own(Column[] row, int z, long column) {
        Column before = null;
        for (Column c = row[z]; ; c = c.next) {
            if (c.owner != this.owner) {
                c = new Column(c.column, c.low, c.count, c.sections.clone(), c.next, this.owner);
                if (before == null) row[z] = c;
                else before.next = c;
            }
            if (c.column == column) return c;
            before = c;
        }
    }

    @Override
    public DataLayer put(long key, DataLayer value) {
        if (value == null) return this.remove(key);
        int y = height(key), spot = spot(key), z = spot % SIDE;
        long column = key >>> 20;
        boolean there = this.find(key) != null;
        Column[] row = this.ownRow(spot / SIDE);
        Column c;
        if (there) {
            c = this.own(row, z, column);
            int i = y - c.low;
            if (i < 0 || i >= c.sections.length) {                      // eight more at a time
                int low = Math.min(c.low, y & ~7), high = Math.max(c.low + c.sections.length, (y & ~7) + 8);
                DataLayer[] more = new DataLayer[high - low];
                System.arraycopy(c.sections, 0, more, c.low - low, c.sections.length);
                c.sections = more;
                c.low = low;
            }
        } else {
            c = row[z] = new Column(column, y & ~7, 0, new DataLayer[8], row[z], this.owner);
        }
        int i = y - c.low;
        DataLayer old = c.sections[i];
        c.sections[i] = value;
        if (old == null) {
            c.count++;
            this.count++;
        }
        if (VERIFY && this.check != null) LightCheck.same(this.check.put(key, value), old);
        return old;
    }

    @Override
    public DataLayer remove(long key) {
        DataLayer old = this.look(key);
        if (VERIFY && this.check != null) LightCheck.same(this.check.remove(key), old);
        if (old == null) return null;
        int spot = spot(key), z = spot % SIDE;
        long column = key >>> 20;
        Column[] row = this.ownRow(spot / SIDE);
        Column c = this.own(row, z, column);
        c.sections[height(key) - c.low] = null;
        this.count--;
        if (--c.count == 0) {
            if (row[z] == c) {
                row[z] = c.next;
            } else {
                Column before = row[z];
                while (before.next != c) before = before.next;
                before.next = c.next;
            }
        }
        return old;
    }

    /** A copy that shares everything; both sides copy what they write to from here on. */
    @Override
    public LightSections clone() {
        LightSections r = new LightSections(this.rows.clone(), this.count);
        this.ownRows = null;
        this.owner = null;
        if (VERIFY && this.check != null) {
            r.check = this.check.clone();
            LightCheck.copied(this, r.plain(), r.check);
        }
        return r;
    }

    @Override
    public int size() {
        return this.count;
    }

    @Override
    public boolean isEmpty() {
        return this.count == 0;
    }

    @Override
    public void clear() {
        java.util.Arrays.fill(this.rows, null);
        this.ownRows = null;
        this.owner = null;
        this.count = 0;
        if (this.check != null) this.check.clear();
    }

    /* ---------------------------------------------------------------- everything else a map can do; the game asks for none of it */

    /** The content as an ordinary map of its own. */
    Long2ObjectOpenHashMap<DataLayer> plain() {
        Long2ObjectOpenHashMap<DataLayer> r = new Long2ObjectOpenHashMap<>(this.count);
        for (Column[] row : this.rows) if (row != null) for (Column first : row) for (Column c = first; c != null; c = c.next) {
            for (int i = 0; i < c.sections.length; i++) if (c.sections[i] != null) r.put(c.column << 20 | c.low + i & 0xFFFFFL, c.sections[i]);
        }
        return r;
    }

    private Long2ObjectMap<DataLayer> view() {
        return Long2ObjectMaps.unmodifiable(this.plain());
    }

    @Override
    public FastEntrySet<DataLayer> long2ObjectEntrySet() {
        return new LightViews.Entries(this.plain());
    }

    @Override
    public LongSet keySet() {
        return this.view().keySet();
    }

    @Override
    public ObjectCollection<DataLayer> values() {
        return this.view().values();
    }

    @Override
    public boolean containsValue(Object v) {
        return this.plain().containsValue(v);
    }

    @Override
    public DataLayer getOrDefault(long key, DataLayer other) {
        DataLayer r = this.get(key);
        return r != null ? r : other;
    }

    @Override
    public DataLayer putIfAbsent(long key, DataLayer value) {
        DataLayer r = this.get(key);
        if (r == null) this.put(key, value);
        return r;
    }

    @Override
    public boolean remove(long key, Object value) {
        DataLayer r = this.get(key);
        if (r == null || !r.equals(value)) return false;
        this.remove(key);
        return true;
    }

    @Override
    public boolean replace(long key, DataLayer old, DataLayer value) {
        DataLayer r = this.get(key);
        if (r == null || !r.equals(old)) return false;
        this.put(key, value);
        return true;
    }

    @Override
    public DataLayer replace(long key, DataLayer value) {
        return this.get(key) == null ? null : this.put(key, value);
    }

    @Override
    public DataLayer computeIfAbsent(long key, LongFunction<? extends DataLayer> f) {
        DataLayer r = this.get(key);
        if (r != null) return r;
        r = f.apply(key);
        if (r != null) this.put(key, r);
        return r;
    }

    @Override
    public DataLayer computeIfAbsent(long key, Long2ObjectFunction<? extends DataLayer> f) {
        DataLayer r = this.get(key);
        if (r != null || !f.containsKey(key)) return r;
        r = f.get(key);
        if (r != null) this.put(key, r);
        return r;
    }

    @Override
    public DataLayer computeIfPresent(long key, BiFunction<? super Long, ? super DataLayer, ? extends DataLayer> f) {
        return this.get(key) == null ? null : this.compute(key, f);
    }

    @Override
    public DataLayer compute(long key, BiFunction<? super Long, ? super DataLayer, ? extends DataLayer> f) {
        DataLayer r = f.apply(key, this.get(key));
        if (r == null) this.remove(key);
        else this.put(key, r);
        return r;
    }

    @Override
    public DataLayer merge(long key, DataLayer value, BiFunction<? super DataLayer, ? super DataLayer, ? extends DataLayer> f) {
        DataLayer old = this.get(key), r = old == null ? value : f.apply(old, value);
        if (r == null) this.remove(key);
        else this.put(key, r);
        return r;
    }

    @Override
    public void putAll(Map<? extends Long, ? extends DataLayer> m) {
        for (Map.Entry<? extends Long, ? extends DataLayer> e : m.entrySet()) this.put(e.getKey().longValue(), e.getValue());
    }

    @Override
    public void defaultReturnValue(DataLayer r) {
        if (r != null) throw new UnsupportedOperationException("the default of a light section map is null");
    }

    @Override
    public boolean trim() {
        return true;
    }

    @Override
    public boolean trim(int n) {
        return true;
    }

    @Override
    public int hashCode() {
        return this.plain().hashCode();
    }

    @Override
    public boolean equals(Object o) {
        return o == this || this.plain().equals(o);
    }
}
