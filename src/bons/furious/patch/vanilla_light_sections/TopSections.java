package bons.furious.patch.vanilla_light_sections;

import it.unimi.dsi.fastutil.ints.IntCollection;
import it.unimi.dsi.fastutil.longs.Long2IntFunction;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.LongFunction;
import java.util.function.LongToIntFunction;

/**
 * Bons and Furious switch vanilla_light_section_copies, part 2 of 2: the highest light section of every column, which the
 * sky light copies together with its sections (SkyDataLayerStorageMap.topSections). The same table as LightSections, with
 * one number per column; the entries are never changed, only replaced.
 */
public final class TopSections extends Long2IntOpenHashMap {
    private static final int SIDE = LightSections.SIDE;

    private static final class Top {
        final long key;
        final int value;
        final Top next;

        Top(long key, int value, Top next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }

        /** This chain without a key. */
        Top without(long key) {
            if (this.key == key) return this.next;
            return new Top(this.key, this.value, this.next.without(key));
        }

        /** This chain with another value for a key. */
        Top with(long key, int value) {
            if (this.key == key) return new Top(key, value, this.next);
            return new Top(this.key, this.value, this.next.with(key, value));
        }
    }

    private final Top[][] rows;
    private boolean[] ownRows;
    private int count;
    private Long2IntOpenHashMap check;

    private TopSections(Top[][] rows, int count) {
        super(0);
        this.rows = rows;
        this.count = count;
    }

    public static Long2IntOpenHashMap of(Long2IntOpenHashMap map) {
        if (!LightSections.enabled || map == null || map.getClass() != Long2IntOpenHashMap.class) return map;
        TopSections r = new TopSections(new Top[SIDE][], 0);
        if (LightSections.VERIFY) r.check = new Long2IntOpenHashMap();
        r.defaultReturnValue(map.defaultReturnValue());
        for (Long2IntMap.Entry e : map.long2IntEntrySet()) r.put(e.getLongKey(), e.getIntValue());
        return r;
    }

    private Top find(long key) {
        int spot = LightSections.spot(key);
        Top[] row = this.rows[spot / SIDE];
        if (row == null) return null;
        Top t = row[spot % SIDE];
        while (t != null && t.key != key) t = t.next;
        return t;
    }

    @Override
    public int get(long key) {
        Top t = this.find(key);
        int r = t == null ? this.defRetValue : t.value;
        if (LightSections.VERIFY && this.check != null) LightCheck.same(this.check.get(key), r);
        return r;
    }

    @Override
    public boolean containsKey(long key) {
        return this.find(key) != null;
    }

    private Top[] ownRow(int x) {
        if (this.ownRows == null) this.ownRows = new boolean[SIDE];
        Top[] row = this.rows[x];
        if (this.ownRows[x]) return row;
        row = row == null ? new Top[SIDE] : row.clone();
        this.ownRows[x] = true;
        return this.rows[x] = row;
    }

    @Override
    public int put(long key, int value) {
        Top old = this.find(key);
        if (LightSections.VERIFY && this.check != null) LightCheck.same(this.check.put(key, value), old == null ? this.defRetValue : old.value);
        if (old != null && old.value == value) return value;
        int spot = LightSections.spot(key), z = spot % SIDE;
        Top[] row = this.ownRow(spot / SIDE);
        if (old == null) {
            row[z] = new Top(key, value, row[z]);
            this.count++;
            return this.defRetValue;
        }
        row[z] = row[z].with(key, value);
        return old.value;
    }

    @Override
    public int remove(long key) {
        Top old = this.find(key);
        if (LightSections.VERIFY && this.check != null) LightCheck.same(this.check.remove(key), old == null ? this.defRetValue : old.value);
        if (old == null) return this.defRetValue;
        int spot = LightSections.spot(key), z = spot % SIDE;
        Top[] row = this.ownRow(spot / SIDE);
        row[z] = row[z].without(key);
        this.count--;
        return old.value;
    }

    @Override
    public TopSections clone() {
        TopSections r = new TopSections(this.rows.clone(), this.count);
        this.ownRows = null;
        if (LightSections.VERIFY && this.check != null) r.check = this.check.clone();
        r.defaultReturnValue(this.defRetValue);
        return r;
    }

    @Override
    public void defaultReturnValue(int r) {
        super.defaultReturnValue(r);
        if (this.check != null) this.check.defaultReturnValue(r);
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
        this.count = 0;
        if (this.check != null) this.check.clear();
    }

    /* ---------------------------------------------------------------- everything else a map can do; the game asks for none of it */

    Long2IntOpenHashMap plain() {
        Long2IntOpenHashMap r = new Long2IntOpenHashMap(this.count);
        r.defaultReturnValue(this.defRetValue);
        for (Top[] row : this.rows) if (row != null) for (Top first : row) for (Top t = first; t != null; t = t.next) r.put(t.key, t.value);
        return r;
    }

    private Long2IntMap view() {
        return Long2IntMaps.unmodifiable(this.plain());
    }

    @Override
    public FastEntrySet long2IntEntrySet() {
        return new LightViews.Tops(this.plain());
    }

    @Override
    public LongSet keySet() {
        return this.view().keySet();
    }

    @Override
    public IntCollection values() {
        return this.view().values();
    }

    @Override
    public boolean containsValue(int v) {
        return this.plain().containsValue(v);
    }

    @Override
    public int addTo(long key, int more) {
        int old = this.get(key);
        this.put(key, old + more);
        return old;
    }

    @Override
    public int getOrDefault(long key, int other) {
        return this.containsKey(key) ? this.get(key) : other;
    }

    @Override
    public int putIfAbsent(long key, int value) {
        if (this.containsKey(key)) return this.get(key);
        this.put(key, value);
        return this.defRetValue;
    }

    @Override
    public boolean remove(long key, int value) {
        if (!this.containsKey(key) || this.get(key) != value) return false;
        this.remove(key);
        return true;
    }

    @Override
    public boolean replace(long key, int old, int value) {
        if (!this.containsKey(key) || this.get(key) != old) return false;
        this.put(key, value);
        return true;
    }

    @Override
    public int replace(long key, int value) {
        return this.containsKey(key) ? this.put(key, value) : this.defRetValue;
    }

    @Override
    public int computeIfAbsent(long key, LongToIntFunction f) {
        if (this.containsKey(key)) return this.get(key);
        int r = f.applyAsInt(key);
        this.put(key, r);
        return r;
    }

    @Override
    public int computeIfAbsentNullable(long key, LongFunction<? extends Integer> f) {
        if (this.containsKey(key)) return this.get(key);
        Integer r = f.apply(key);
        if (r == null) return this.defRetValue;
        this.put(key, r.intValue());
        return r;
    }

    @Override
    public int computeIfAbsent(long key, Long2IntFunction f) {
        if (this.containsKey(key)) return this.get(key);
        if (!f.containsKey(key)) return this.defRetValue;
        int r = f.get(key);
        this.put(key, r);
        return r;
    }

    @Override
    public int computeIfPresent(long key, BiFunction<? super Long, ? super Integer, ? extends Integer> f) {
        return this.containsKey(key) ? this.compute(key, f) : this.defRetValue;
    }

    @Override
    public int compute(long key, BiFunction<? super Long, ? super Integer, ? extends Integer> f) {
        Integer r = f.apply(key, this.containsKey(key) ? this.get(key) : null);
        if (r == null) {
            this.remove(key);
            return this.defRetValue;
        }
        this.put(key, r.intValue());
        return r;
    }

    @Override
    public int merge(long key, int value, BiFunction<? super Integer, ? super Integer, ? extends Integer> f) {
        if (!this.containsKey(key)) {
            this.put(key, value);
            return value;
        }
        Integer r = f.apply(this.get(key), value);
        if (r == null) {
            this.remove(key);
            return this.defRetValue;
        }
        this.put(key, r.intValue());
        return r;
    }

    @Override
    public void putAll(Map<? extends Long, ? extends Integer> m) {
        for (Map.Entry<? extends Long, ? extends Integer> e : m.entrySet()) this.put(e.getKey().longValue(), e.getValue().intValue());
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
