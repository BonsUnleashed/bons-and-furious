package bons.furious.patch.valkyrien_rooms;

import it.unimi.dsi.fastutil.objects.AbstractObject2DoubleMap;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleMaps;
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import java.util.Arrays;
import java.util.Map;
import java.util.NoSuchElementException;
import org.valkyrienskies.core.api.world.connectivity.DoubleAugmentation;

/**
 * The values of one node of a sealed-room graph (position, size and volume; other mods can add more). DU makes a hash map for
 * every node of a tree whenever something below it changes, a million times for one ship. Here the names are shared by all
 * nodes and the values are a small array. Never changed after it is made, like the maps it stands for: DU copies before it
 * writes.
 */
public final class NodeValues extends AbstractObject2DoubleMap<DoubleAugmentation> {
    private static final long serialVersionUID = 1L;
    /** the last sets of names seen; an old one is simply made again */
    private static final Names[] KNOWN = new Names[32];
    private static int next;

    private final transient Names names;
    private final double[] values;

    private NodeValues(Names names, double[] values) {
        this.names = names;
        this.values = values;
    }

    /** A list of names, and how it goes together with others. */
    private static final class Names {
        final DoubleAugmentation[] list;
        private volatile Join[] joins = {};

        Names(DoubleAugmentation[] list) {
            this.list = list;
        }

        int find(Object name) {
            DoubleAugmentation[] l = this.list;
            for (int i = 0; i < l.length; i++) if (l[i] == name) return i;
            for (int i = 0; i < l.length; i++) if (l[i].equals(name)) return i;
            return -1;
        }

        Join join(Names other) {
            Join[] js = this.joins;
            for (Join j : js) if (j.other == other) return j;
            Join j = new Join(this, other);
            Join[] more = js.length < 16 ? Arrays.copyOf(js, js.length + 1) : new Join[1];
            more[more.length - 1] = j;
            this.joins = more;
            return j;
        }
    }

    /** All names of two lists, and where each one is in the first and in the second (-1: not there). */
    private static final class Join {
        final Names other, all;
        final int[] first, second;

        Join(Names a, Names b) {
            this.other = b;
            DoubleAugmentation[] l = Arrays.copyOf(a.list, a.list.length + b.list.length);
            int n = a.list.length;
            for (DoubleAugmentation name : b.list) if (a.find(name) < 0) l[n++] = name;
            this.all = n == a.list.length ? a : n == b.list.length ? b : known(Arrays.copyOf(l, n));
            this.first = new int[n];
            this.second = new int[n];
            for (int i = 0; i < n; i++) {
                this.first[i] = a.find(this.all.list[i]);
                this.second[i] = b.find(this.all.list[i]);
            }
        }
    }

    private static Names known(DoubleAugmentation[] list) {
        synchronized (KNOWN) {
            search:
            for (Names n : KNOWN) {
                if (n == null || n.list.length != list.length) continue;
                for (DoubleAugmentation name : list) if (n.find(name) < 0) continue search;
                return n;
            }
            Names n = new Names(list);
            KNOWN[next++ & KNOWN.length - 1] = n;
            return n;
        }
    }

    /** The same values as an array; an empty map and anything that is not a plain hash map stay as they are. */
    public static Object2DoubleMap<DoubleAugmentation> of(Object2DoubleMap<DoubleAugmentation> map) {
        if (map == null || map.getClass() != Object2DoubleOpenHashMap.class || map.isEmpty() || map.defaultReturnValue() != 0.0 || map.containsKey(null)) return map;
        Names names = known(map.keySet().toArray(new DoubleAugmentation[0]));
        double[] v = new double[names.list.length];
        for (int i = 0; i < v.length; i++) v[i] = map.getDouble(names.list[i]);
        return new NodeValues(names, v);
    }

    /** Can these two be added here: each one of ours or empty. */
    public static boolean known(Object2DoubleMap<DoubleAugmentation> a, Object2DoubleMap<DoubleAugmentation> b) {
        return (a instanceof NodeValues || a.isEmpty()) && (b instanceof NodeValues || b.isEmpty());
    }

    /** The loops of DU$a.a(Object, Object): the values of two parts of a tree together, or the empty map given. */
    public static Object2DoubleMap<DoubleAugmentation> join(Object2DoubleMap<DoubleAugmentation> a, Object2DoubleMap<DoubleAugmentation> b, Object2DoubleMap<DoubleAugmentation> empty) {
        if (a instanceof NodeValues x) return b instanceof NodeValues y ? x.with(y) : x.alone();
        return b instanceof NodeValues y ? y.alone() : empty;
    }
    private NodeValues with(NodeValues y) {
        double[] v = this.values, w = y.values;
        if (this.names == y.names) {
            DoubleAugmentation[] l = this.names.list;
            double[] r = new double[l.length];
            for (int i = 0; i < r.length; i++) r[i] = l[i].combineDouble(w[i], v[i]);
            return new NodeValues(this.names, r);
        }
        Join j = this.names.join(y.names);
        DoubleAugmentation[] l = j.all.list;
        int[] first = j.first, second = j.second;
        double[] r = new double[l.length];
        for (int i = 0; i < r.length; i++) {
            int f = first[i], s = second[i];
            // the original writes a name of both parts twice; the second time, with the second part first, stays
            r[i] = s >= 0 ? l[i].combineDouble(w[s], f >= 0 ? v[f] : 0.0) : l[i].combineDouble(v[f], 0.0);
        }
        return new NodeValues(j.all, r);
    }

    /** Together with a part that has no values. */
    private NodeValues alone() {
        double[] r = new double[this.values.length];
        for (int i = 0; i < r.length; i++) r[i] = this.names.list[i].combineDouble(this.values[i], 0.0);
        return new NodeValues(this.names, r);
    }

    /** DU's own way, for the check. */
    public static Object2DoubleMap<DoubleAugmentation> slow(Object2DoubleMap<DoubleAugmentation> a, Object2DoubleMap<DoubleAugmentation> b) {
        if (a.size() == 0 && b.size() == 0) return Object2DoubleMaps.emptyMap();
        Object2DoubleMap<DoubleAugmentation> r = new Object2DoubleOpenHashMap<>();
        for (Object2DoubleMap.Entry<DoubleAugmentation> e : a.object2DoubleEntrySet()) {
            r.put(e.getKey(), e.getKey().combineDouble(e.getDoubleValue(), b.getOrDefault((Object) e.getKey(), 0.0)));
        }
        for (Object2DoubleMap.Entry<DoubleAugmentation> e : b.object2DoubleEntrySet()) {
            r.put(e.getKey(), e.getKey().combineDouble(e.getDoubleValue(), a.getOrDefault((Object) e.getKey(), 0.0)));
        }
        return r;
    }

    /** null: the same names with the same values to the last bit. */
    public static String check(Object2DoubleMap<DoubleAugmentation> a, Object2DoubleMap<DoubleAugmentation> b, Object2DoubleMap<DoubleAugmentation> mine) {
        Object2DoubleMap<DoubleAugmentation> own = slow(a, b);
        if (own.size() != mine.size()) return own.size() + " values / " + mine.size();
        for (Object2DoubleMap.Entry<DoubleAugmentation> e : own.object2DoubleEntrySet()) {
            if (!mine.containsKey(e.getKey()) || !same(e.getDoubleValue(), mine.getDouble(e.getKey()))) return e.getKey().getKey() + " " + e.getDoubleValue() + " / " + mine.getDouble(e.getKey());
        }
        return own.equals(mine) && mine.equals(own) && own.hashCode() == mine.hashCode() ? null : "equals";
    }

    private static boolean same(double x, double y) {
        return Double.doubleToLongBits(x) == Double.doubleToLongBits(y);
    }

    @Override
    public int size() {
        return this.values.length;
    }

    @Override
    public double getDouble(Object name) {
        int i = this.names.find(name);
        return i < 0 ? 0.0 : this.values[i];
    }

    @Override
    public double getOrDefault(Object name, double other) {
        int i = this.names.find(name);
        return i < 0 ? other : this.values[i];
    }

    @Override
    public boolean containsKey(Object name) {
        return this.names.find(name) >= 0;
    }

    @Override
    public boolean equals(Object o) {
        if (o == this) return true;
        if (!(o instanceof NodeValues n)) return super.equals(o);
        double[] v = this.values, w = n.values;
        if (v.length != w.length) return false;
        if (this.names == n.names) {
            for (int i = 0; i < v.length; i++) if (!same(v[i], w[i])) return false;
            return true;
        }
        for (int i = 0; i < v.length; i++) {
            int k = n.names.find(this.names.list[i]);
            if (k < 0 || !same(v[i], w[k])) return false;
        }
        return true;
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }

    @Override
    public ObjectSet<Object2DoubleMap.Entry<DoubleAugmentation>> object2DoubleEntrySet() {
        return new Entries();
    }

    private final class Entries extends AbstractObjectSet<Object2DoubleMap.Entry<DoubleAugmentation>> {
        @Override
        public int size() {
            return NodeValues.this.values.length;
        }

        @Override
        public boolean contains(Object o) {
            if (!(o instanceof Map.Entry<?, ?> e) || !(e.getValue() instanceof Double d)) return false;
            int i = NodeValues.this.names.find(e.getKey());
            return i >= 0 && same(NodeValues.this.values[i], d);
        }

        @Override
        public ObjectIterator<Object2DoubleMap.Entry<DoubleAugmentation>> iterator() {
            return new Walk();
        }
    }

    private final class Walk implements ObjectIterator<Object2DoubleMap.Entry<DoubleAugmentation>> {
        private int i;

        @Override
        public boolean hasNext() {
            return this.i < NodeValues.this.values.length;
        }

        @Override
        public Object2DoubleMap.Entry<DoubleAugmentation> next() {
            if (!this.hasNext()) throw new NoSuchElementException();
            int k = this.i++;
            return new BasicEntry<>(NodeValues.this.names.list[k], NodeValues.this.values[k]);
        }
    }
}
