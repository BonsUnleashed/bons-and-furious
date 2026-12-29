package bons.furious.patch.climate_trace;

import bons.pure.terrain.ClimateLinks;
import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.Collections;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.Climate;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_climate_search_trace (Minecraft 1.21.1 world generation; both sides; since 1.1.4). The base of
 * vanilla_biome_fill_columns, lithostitched_jigsaw_biome_first and yungscavebiomes_frosted_fluid_places: on its own it changes nothing.
 *
 * <p>Ported to 1.21.1: Minecraft's climate search is the same code as on 1.20.1; the switches built on this class are three instead of four (Alex's Caves does not exist here).
 *
 * <p>Why it is needed. Climate.RTree.search looks for the climate entry (a leaf) nearest to a target and, when several are exactly as near, keeps the
 * leaf this thread found last in that tree (the thread-local lastResult), or else the first of them in the tree's order. So a look-up that is left out
 * because its answer is not needed still has an effect: it would have changed the leaf the next tied search prefers. About one place in a thousand lies
 * exactly between two biomes. The three switches above leave look-ups out by the thousand, and this class makes sure no tie falls differently for it.
 *
 * <p>The rule. Let S be the leaves at the smallest distance from a target, in the order the tree's own search meets them (its children first to last). A search
 * that starts from leaf L ends on L when L is in S, else on the first leaf of S: SubTree.search replaces its best leaf only by a strictly nearer one, so L stays when
 * nothing is nearer, and otherwise the first leaf at the smallest distance replaces the last one that was not. {@link #after} is that rule, {@link #scan} finds S. With S
 * at hand a search can be followed without making it.
 *
 * <p>A look ({@link Look}) follows whole biome look-ups. While this thread has one open, every search of a climate tree in it is answered here: from S and the leaf the
 * tree would hold, which the look keeps for itself. Nothing outside the look changes, so other mods' code around the trees (TerraBlender) runs as it always does
 * and gets the answers it would get, and the caller learns which trees were asked and what S was in each.
 *
 * <p>A debt ({@link Owed}) is for look-ups that are left out without asking what they would have left in the tree: one at a height nobody knows (a structure whose ground is
 * not measured), or thousands at known places ({@link Places}). The next search of this thread in that tree ends on the same leaf whatever it held, unless one of the leaves it may
 * hold lies in its S behind the first leaf. Where such a tie is between leaves of one biome, as nearly all are, the answer is known all the same: the tree goes on owing, one
 * leaf of S now ({@link Owed#then}). Only a tie between different biomes makes it necessary to find out what was left ({@link #resolve}).
 *
 * <p>-Dbons_and_furious.climateTrace=false turns the three switches off with it.
 */
public final class Trace {
    static final Logger LOGGER = LogUtils.getLogger();
    /** Fixed for the run: debts noted before a change could not be paid after it. */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.climateTrace", "true"));
    /** Returned by {@link #search} when the tree's own search has to run. */
    public static final Object NONE = new Object();
    /** Debts settled by a search that ends on one leaf whatever the tree held / kept by one whose answer is the same whatever it held / found out / found wrong by a check. */
    public static final LongAdder DROPPED = new LongAdder(), KEPT = new LongAdder(), PAID = new LongAdder(), WRONG = new LongAdder();

    /** Debts in one tree from which on it is looked for threads that ended. */
    private static final int MANY = 64;
    private static final String BIOME = "net.minecraft.world.level.biome.";
    /** The method references made in Climate.ParameterList. */
    private static final String REFERENCE = BIOME + "Climate$ParameterList$$Lambda";
    private static final Class<?> SUBTREE, LEAF;
    private static final MethodHandle ROOT, CHILDREN, DISTANCE, SPACE, VALUE, SEARCH, ASK;

    static {
        try {
            Class<?> node = Class.forName(BIOME + "Climate$RTree$Node");
            SUBTREE = Class.forName(BIOME + "Climate$RTree$SubTree");
            LEAF = Class.forName(BIOME + "Climate$RTree$Leaf");
            Class<?> metric = Class.forName(BIOME + "Climate$DistanceMetric"), tree = Class.forName(BIOME + "Climate$RTree");
            MethodHandles.Lookup me = MethodHandles.lookup(), in = MethodHandles.privateLookupIn(node, me);
            ROOT = MethodHandles.privateLookupIn(tree, me).findGetter(tree, "root", node).asType(MethodType.methodType(Object.class, Object.class));
            CHILDREN = MethodHandles.privateLookupIn(SUBTREE, me).findGetter(SUBTREE, "children", node.arrayType())
                    .asType(MethodType.methodType(Object[].class, Object.class));
            DISTANCE = in.findVirtual(node, "distance", MethodType.methodType(long.class, long[].class))
                    .asType(MethodType.methodType(long.class, Object.class, long[].class));
            SPACE = in.findGetter(node, "parameterSpace", Climate.Parameter[].class).asType(MethodType.methodType(Climate.Parameter[].class, Object.class));
            VALUE = MethodHandles.privateLookupIn(LEAF, me).findGetter(LEAF, "value", Object.class).asType(MethodType.methodType(Object.class, Object.class));
            SEARCH = in.findVirtual(node, "search", MethodType.methodType(LEAF, long[].class, LEAF, metric))
                    .asType(MethodType.methodType(Object.class, Object.class, long[].class, Object.class, Object.class));
            ASK = MethodHandles.privateLookupIn(metric, me).findVirtual(metric, "distance", MethodType.methodType(long.class, node, long[].class))
                    .asType(MethodType.methodType(long.class, Object.class, Object.class, long[].class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Trace() {
    }

    /** Climate.RTree, through its mixin. */
    public interface Tree {
        /** The thread-local in which every thread's searches leave their last leaf. */
        ThreadLocal<Object> bons$last();

        Facts bons$facts();

        void bons$facts(Facts facts);

        /** The debts of this tree by thread; null while there never was one. */
        ConcurrentHashMap<Thread, Owed> bons$owed();

        void bons$owed(ConcurrentHashMap<Thread, Owed> owed);
    }

    /** What never changes about a tree; read once, at its first look. */
    public static final class Facts {
        final Object root;
        /** Only vanilla's two node classes. */
        final boolean plain;
        /** Every climate depth at which the depth range of a leaf begins or ends, ascending, each once. */
        final long[] breaks;
        /** The different values (biome holders) of the leaves. */
        final Set<Object> values;

        Facts(Object root, boolean plain, long[] breaks, Set<Object> values) {
            this.root = root;
            this.plain = plain;
            this.breaks = breaks;
            this.values = values;
        }
    }

    static Facts facts(Tree tree) {
        Facts f = tree.bons$facts();
        if (f == null) {
            TreeSet<Long> breaks = new TreeSet<>();
            Set<Object> values = Collections.newSetFromMap(new IdentityHashMap<>());
            boolean plain;
            Object root = null;
            try {
                root = (Object) ROOT.invokeExact((Object) tree);
                plain = read(root, breaks, values);
            } catch (Throwable t) {
                plain = false;
            }
            f = new Facts(root, plain, breaks.stream().mapToLong(Long::longValue).toArray(), values);
            tree.bons$facts(f);
        }
        return f;
    }

    private static boolean read(Object node, Set<Long> breaks, Set<Object> values) throws Throwable {
        if (node.getClass() == LEAF) {
            Climate.Parameter[] space = (Climate.Parameter[]) SPACE.invokeExact(node);
            if (space.length != 7) return false;
            breaks.add(space[4].min());
            breaks.add(space[4].max());
            values.add((Object) VALUE.invokeExact(node));
            return true;
        }
        if (node.getClass() != SUBTREE) return false;
        for (Object child : (Object[]) CHILDREN.invokeExact(node)) if (!read(child, breaks, values)) return false;
        return true;
    }

    /** A biome source, through its mixin: what {@link Chain} found out about it. */
    public interface Source {
        Object bons$chain();

        void bons$chain(Object chain);
    }

    /** Climate.Sampler, through its mixin: 0 = not looked at yet, 1 = its five values besides the depth read x and z only, 2 = they may not. */
    public interface Flat {
        byte bons$flat();

        void bons$flat(byte flat);
    }

    // ------------------------------------------------------------------------------------------------- how far a node is

    /** The metric objects known to be Node.distance; copy on write. One object per place that makes one, and there are three. */
    private static volatile Object[] known = new Object[0];

    /**
     * This metric is Node.distance (distance), which {@link #scan} computes itself. Minecraft and TerraBlender hand a climate tree the method reference Node::distance, made in
     * Climate.ParameterList; one that captures nothing is a single object per place that makes it. It is known by its class, a lambda of ParameterList without fields (who may change
     * that class is known: {@link Chain}, and the guard rows), and by its answers for the first nodes of this tree. vanilla_climate_search_distance_reuse knows these objects as well,
     * but each switch can be off.
     */
    private static boolean plain(Object metric, Object root, long[] target) throws Throwable {
        for (Object k : known) if (k == metric) return true;
        if (metric == null || !metric.getClass().getName().startsWith(REFERENCE)) return false;
        for (Field f : metric.getClass().getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers())) return false;
        if (!distance(metric, root, target)) return false;
        if (root.getClass() == SUBTREE) for (Object child : (Object[]) CHILDREN.invokeExact(root)) if (!distance(metric, child, target)) return false;
        synchronized (Trace.class) {
            Object[] k = known;
            for (Object o : k) if (o == metric) return true;
            if (k.length < 8) {
                k = Arrays.copyOf(k, k.length + 1);
                k[k.length - 1] = metric;
                known = k;
            }
        }
        return true;
    }

    private static boolean distance(Object metric, Object node, long[] target) throws Throwable {
        return (long) ASK.invokeExact(metric, node, target) == (long) DISTANCE.invokeExact(node, target);
    }

    // ------------------------------------------------------------------------------------------------- S and the rule

    /** The leaves at the smallest distance from a target, in the order the tree's search meets them. */
    static final class Near {
        Object[] leaf = new Object[8];
        int n;
        private int used;
        long distance;

        private void add(Object l) {
            if (n == leaf.length) leaf = Arrays.copyOf(leaf, n * 2);
            leaf[n++] = l;
            if (n > used) used = n;
        }

        Object[] copy() {
            return Arrays.copyOf(leaf, n);
        }

        void forget() {
            Arrays.fill(leaf, 0, used, null);
            n = used = 0;
        }
    }

    /** Finds S. {@code hint}: any leaf of this tree or null; only its distance is used, as a bound. */
    static void scan(Object root, long[] target, Object hint, Near out) throws Throwable {
        out.n = 0;
        if (root.getClass() == LEAF) {
            out.distance = (long) DISTANCE.invokeExact(root, target);
            out.add(root);
            return;
        }
        out.distance = hint == null ? Long.MAX_VALUE : (long) DISTANCE.invokeExact(hint, target);
        walk(root, target, out);
        if (out.n == 0) {                                        // the hint was no leaf of this tree
            out.distance = Long.MAX_VALUE;
            walk(root, target, out);
        }
    }

    private static void walk(Object subtree, long[] target, Near out) throws Throwable {
        for (Object child : (Object[]) CHILDREN.invokeExact(subtree)) {
            long d = (long) DISTANCE.invokeExact(child, target);
            if (d > out.distance) continue;                      // a box is never farther than the leaves in it
            if (child.getClass() == LEAF) {
                if (d < out.distance) {
                    out.distance = d;
                    out.n = 0;
                }
                out.add(child);
            } else {
                walk(child, target, out);
            }
        }
    }

    /** The leaf a search ends on that starts from {@code last} (null: the thread has not searched this tree yet). */
    static Object after(Object last, Object[] s, int n) {
        for (int i = 1; i < n; i++) if (s[i] == last) return last;
        return s[0];
    }

    /** The leaves of this S all have the same value: a search that ends on any of them gives the same answer. */
    static boolean firm(Near s) throws Throwable {
        if (s.n < 2) return true;
        Object v = value(s.leaf[0]);
        for (int i = 1; i < s.n; i++) if (value(s.leaf[i]) != v) return false;
        return true;
    }

    static Object value(Object leaf) throws Throwable {
        return (Object) VALUE.invokeExact(leaf);
    }

    static Climate.Parameter depthRange(Object leaf) throws Throwable {
        return ((Climate.Parameter[]) SPACE.invokeExact(leaf))[4];
    }

    // ------------------------------------------------------------------------------------------------- looks

    /** One followed look-up (or several in a row). Belongs to one thread and is used again and again; {@link #close} drops every reference. */
    static final class Look {
        private static final int OFF = 0, NOTE = 1, FOLLOW = 2;
        private int mode;
        /** The trees asked, in the order of their first search. */
        int n;
        Tree[] tree = new Tree[4];
        /** The target of this look-up: every tree it asks is asked about the same one. */
        long[] asked;
        /** This look-up has searched the tree. */
        private boolean[] done = new boolean[4];
        Near[] near = {new Near(), new Near(), new Near(), new Near()};
        /** FOLLOW: the leaf each of them would hold now, or an {@link Owed}: one of a few leaves with the same value. */
        Object[] leaf = new Object[4];
        /** A search was asked for that this class cannot describe by S, or one look-up asked about two different targets. The leaves are right all the same. */
        boolean odd;
        /** FOLLOW, and only S counts: a tree nobody told this look about ({@link #holds}) gives the first leaf of S, whatever it holds or is owed. */
        private boolean blind;
        private Look outer;
        private Look inner;

        int find(Tree t) {
            for (int i = 0; i < n; i++) if (tree[i] == t) return i;
            return -1;
        }

        private int add(Tree t) {
            if (n == tree.length) {
                tree = Arrays.copyOf(tree, n * 2);
                done = Arrays.copyOf(done, n * 2);
                leaf = Arrays.copyOf(leaf, n * 2);
                near = Arrays.copyOf(near, n * 2);
                for (int i = n; i < near.length; i++) near[i] = new Near();
            }
            tree[n] = t;
            done[n] = false;
            leaf[n] = null;
            near[n].n = 0;
            return n++;
        }

        /** The tree holds this now: a leaf, null (none yet), or an {@link Owed}. */
        void holds(Tree t, Object last) {
            int i = find(t);
            if (i < 0) i = add(t);                               // first: it may put longer arrays in place
            leaf[i] = last;
        }

        /** This look-up has asked the tree. */
        boolean asked(int i) {
            return done[i];
        }

        /** The next look-up is another possibility, not a later one: the trees hold what they really hold. */
        void again() {
            n = 0;
            asked = null;
            odd = false;
        }

        /** The next look-up follows the last one: the trees hold what that one left. */
        void next() {
            for (int i = 0; i < n; i++) {
                done[i] = false;
                near[i].n = 0;
            }
            asked = null;
            odd = false;
        }

        void close() {
            Arrays.fill(tree, null);
            Arrays.fill(leaf, null);
            asked = null;
            for (Near s : near) s.forget();
            n = 0;
            mode = OFF;
            blind = false;
            Look o = outer;
            if (o != null) {
                outer = null;
                LOOK.set(o);
            }
        }
    }

    private static final ThreadLocal<Look> LOOK = ThreadLocal.withInitial(Look::new);

    /** Until it is closed, this thread's climate searches are followed and change nothing. */
    static Look follow() {
        return open(Look.FOLLOW);
    }

    /** As {@link #follow}, for S alone: what the trees hold and what they are owed is not asked. */
    static Look blind() {
        Look k = open(Look.FOLLOW);
        k.blind = true;
        return k;
    }

    /** Until it is closed, this thread's climate searches run as always and the trees they ask are noted (checks only). */
    static Look note() {
        return open(Look.NOTE);
    }

    private static Look open(int mode) {
        Look k = LOOK.get();
        if (k.mode != Look.OFF) {                                // a debt is paid inside a look: that look waits
            Look in = k.inner;
            if (in == null) in = k.inner = new Look();
            in.outer = k;
            LOOK.set(in);
            k = in;
        }
        k.mode = mode;
        k.again();
        return k;
    }

    // ------------------------------------------------------------------------------------------------- the tree's search

    /** Start of Climate.RTree.search: the value to return at once, or {@link #NONE} when the search runs as always. */
    public static Object search(Tree tree, Climate.TargetPoint point, Object metric) {
        Look k = LOOK.get();
        try {
            if (k.mode == Look.FOLLOW) return followed(k, tree, point, metric);
            if (k.mode == Look.NOTE && k.find(tree) < 0) k.add(tree);
            ConcurrentHashMap<Thread, Owed> all = tree.bons$owed();
            if (all == null) return NONE;
            Owed owed = all.get(Thread.currentThread());
            return owed == null ? NONE : owing(tree, owed, point, metric);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    /** What Climate.TargetPoint.toParameterArray gives. */
    static long[] array(Climate.TargetPoint p) {
        return new long[] {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness(), 0L};
    }

    private static Object followed(Look k, Tree tree, Climate.TargetPoint point, Object metric) throws Throwable {
        long[] t = array(point);
        Facts facts = facts(tree);
        boolean plain = facts.plain && plain(metric, facts.root, t);
        if (k.asked == null) k.asked = t;
        else if (!Arrays.equals(k.asked, t)) k.odd = true;
        int i = k.find(tree);
        Owed owed = null;
        Object last;
        if (i >= 0) {
            last = k.leaf[i];
            if (k.done[i] && plain && !k.odd) return answer(last);      // the same question again: the leaf it left is the answer
        } else {
            i = k.add(tree);
            if (!k.blind) owed = owed(tree);
            if (owed != null && owed.known) owed = null;         // checks only: the tree holds the right leaf
            last = k.blind ? null : owed != null ? owed : tree.bons$last().get();
        }
        k.done[i] = true;
        if (!plain) {                                            // not vanilla's distance: that metric's own search, without storing its leaf in the tree
            if (last instanceof Owed o) last = found(tree, o, owed);
            k.odd = true;
            k.near[i].n = 0;
            Object found = (Object) SEARCH.invokeExact(facts.root, t, last, metric);
            k.leaf[i] = found;
            return value(found);
        }
        Near s = k.near[i];
        scan(facts.root, t, last == null || last instanceof Owed ? tree.bons$last().get() : last, s);
        Object leaf = last instanceof Owed o ? o.then(s.leaf, s.n) : after(last, s.leaf, s.n);
        if (leaf == null) leaf = after(found(tree, (Owed) last, owed), s.leaf, s.n);
        k.leaf[i] = leaf;
        return answer(leaf);
    }

    /** What the tree holds is needed. {@code own}: this is the debt the tree has right now, which is settled with it. */
    private static Object found(Tree tree, Owed o, Owed own) throws Throwable {
        if (o != own) return resolve(tree, o);
        pay(tree, own);
        return tree.bons$last().get();
    }

    /** The value of the leaf, or of all the leaves it can be. */
    private static Object answer(Object leaf) throws Throwable {
        return value(leaf instanceof Owed o ? o.can[0] : leaf);
    }

    // ------------------------------------------------------------------------------------------------- debts

    /** Look-ups that were left out. */
    abstract static class Skip {
        /**
         * Goes back over them from the last one: tells {@code ties} what each search of this tree would have met, until it is decided or there are no more. Returns what the
         * tree held before the first of them: a leaf, null (none yet) or an older {@link Owed}. Changes no tree.
         */
        abstract Object back(Tree t, Ties ties) throws Throwable;

        /** About how many look-ups {@link #back} and everything before it can take. */
        abstract int cost();

        /** These look-ups and no later ones: a list a thread goes on writing gives a mark. */
        Skip frozen() {
            return this;
        }
    }

    /** What a leaf would have come to through the searches met so far, going back from the last one. */
    static final class Ties {
        private static final Object[] NONE = new Object[0];
        /** from[i] comes to to[i], any other leaf to {@link #other}; null: nothing met yet, every leaf stays what it is. */
        private Object[] from, to;
        private Object other;
        /** Every leaf comes to the same one. */
        boolean decided;

        Object through(Object leaf) {
            if (from == null) return leaf;
            for (int i = 0; i < from.length; i++) if (from[i] == leaf) return to[i];
            return other;
        }

        /** The search before the ones met so far had this S. */
        void met(Object[] s, int n) {
            put(s, 1, s, n, s[0]);
        }

        /** Before the ones met so far, f[i] became g[i] and any other leaf became h. */
        private void put(Object[] f, int first, Object[] g, int end, Object h) {
            Object o = through(h);
            int m = 0;
            Object[] a = new Object[end - first], b = new Object[end - first];
            for (int i = first; i < end; i++) {
                Object x = through(g[i]);
                if (x == o) continue;
                a[m] = f[i];
                b[m++] = x;
            }
            decided = m == 0;
            from = m == 0 ? NONE : m == a.length ? a : Arrays.copyOf(a, m);
            to = m == 0 ? NONE : m == b.length ? b : Arrays.copyOf(b, m);
            other = o;
        }
    }

    /** What this thread does not know about a tree: which leaf it holds. Never changes. */
    public static final class Owed {
        /** A debt that would take more look-ups than this to find out is settled when the next look-ups are to be left out behind it. */
        static final int FAR = 16384;

        final Skip skip;
        /** What the searches since made of the leaf those look-ups would have left: from[i] became to[i], any other leaf became {@link #other}; null: there was no such search. */
        private final Object[] from, to;
        private final Object other;
        /** Every leaf it can be (null among them: the thread had not searched the tree); null: any leaf of the tree. */
        final Object[] can;
        /** Checks only: the look-ups were made as well, so the tree holds the right leaf and the next search shows whether the rule finds it. */
        final boolean known;

        Owed(Skip skip, Object[] can, boolean known) {
            this(skip, null, null, null, can, known);
        }

        private Owed(Skip skip, Object[] from, Object[] to, Object other, Object[] can, boolean known) {
            this.skip = skip;
            this.from = from;
            this.to = to;
            this.other = other;
            this.can = can;
            this.known = known;
        }

        /** What the searches since made of this leaf. */
        Object through(Object leaf) {
            if (from == null) return leaf;
            for (int i = 0; i < from.length; i++) if (from[i] == leaf) return to[i];
            return other;
        }

        /** Where a list goes on being written: this debt as it stands. */
        Owed frozen() {
            Skip f = skip.frozen();
            return f == skip ? this : new Owed(f, from, to, other, can, known);
        }

        /**
         * A search with this S follows. The leaf it ends on when that is the same whatever the tree holds; else, when all the leaves it can end on have the same value, what the
         * tree owes from then on (this object when nothing changed); null: what the tree holds has to be found out.
         */
        Object then(Object[] s, int n) throws Throwable {
            if (n == 1) return s[0];
            Object[] out = can;
            boolean same = can != null;
            if (can == null) {
                out = Arrays.copyOf(s, n);
            } else {
                for (int i = 0; i < can.length && same; i++) same = after(can[i], s, n) == can[i];
                if (!same) {
                    out = new Object[can.length];
                    int m = 0;
                    for (Object c : can) {
                        Object a = after(c, s, n);
                        int j = 0;
                        while (j < m && out[j] != a) j++;
                        if (j == m) out[m++] = a;
                    }
                    if (m < out.length) out = Arrays.copyOf(out, m);
                }
                if (out.length == 1) return out[0];
            }
            Object v = value(out[0]);
            for (int i = 1; i < out.length; i++) if (value(out[i]) != v) return null;
            if (same) return this;
            if (from == null) {
                Object[] f = Arrays.copyOfRange(s, 1, n);
                return new Owed(skip.frozen(), f, f, s[0], out, known);
            }
            Object[] g = new Object[to.length];
            for (int i = 0; i < g.length; i++) g[i] = after(to[i], s, n);
            return new Owed(skip, from, g, after(other, s, n), out, known);
        }
    }

    /** The leaf a tree with this debt holds. Changes no tree. */
    static Object resolve(Tree t, Owed owed) throws Throwable {
        Ties ties = new Ties();
        Object held = owed;
        while (held instanceof Owed o) {
            if (o.from != null) ties.put(o.from, 0, o.to, o.to.length, o.other);
            if (ties.decided) return ties.other;
            held = o.skip.back(t, ties);
            if (ties.decided) return ties.other;
        }
        return ties.through(held);
    }

    static Owed owed(Tree tree) {
        ConcurrentHashMap<Thread, Owed> all = tree.bons$owed();
        return all == null ? null : all.get(Thread.currentThread());
    }

    static void owe(Tree tree, Owed owed) {
        ConcurrentHashMap<Thread, Owed> all = tree.bons$owed();
        if (all == null) {
            synchronized (tree) {
                all = tree.bons$owed();
                if (all == null) tree.bons$owed(all = new ConcurrentHashMap<>());
            }
        }
        // a debt keeps its look-ups (and the tree its debts): those of threads that ended, as a pool's idle ones do, are thrown away
        if (all.put(Thread.currentThread(), owed) == null && all.size() > MANY) all.keySet().removeIf(t -> !t.isAlive());
        if (!owed.known) ClimateLinks.forget();
    }

    static void drop(Tree tree) {
        ConcurrentHashMap<Thread, Owed> all = tree.bons$owed();
        if (all != null) all.remove(Thread.currentThread());
    }

    /** Finds out what the look-ups that were left out would have left: the tree holds that leaf. */
    static void pay(Tree tree, Owed owed) throws Throwable {
        drop(tree);                                              // first, so that nothing below meets it again
        if (owed.known) return;
        PAID.increment();
        tree.bons$last().set(resolve(tree, owed));
        ClimateLinks.forget();
    }

    /** A search of a tree whose last leaf is not known exactly. */
    private static Object owing(Tree tree, Owed owed, Climate.TargetPoint point, Object metric) throws Throwable {
        if (owed.known) return checked(tree, owed, point, metric);
        Facts facts = facts(tree);
        long[] target = array(point);
        if (!facts.plain || !plain(metric, facts.root, target)) {
            pay(tree, owed);
            return NONE;
        }
        Near s = new Near();
        scan(facts.root, target, tree.bons$last().get(), s);
        return answer(next(tree, owed, s.leaf, s.n));
    }

    /** The tree is searched with this S, or that search is left out as well: the leaf it then holds, or what it then owes. */
    static Object next(Tree tree, Owed owed, Object[] s, int n) throws Throwable {
        Object next = owed.then(s, n);
        if (next instanceof Owed o) {
            KEPT.increment();
            if (o != owed) owe(tree, o);
            return o;
        }
        if (next == null) {
            pay(tree, owed);
            next = after(tree.bons$last().get(), s, n);
        } else {
            drop(tree);
            DROPPED.increment();
        }
        tree.bons$last().set(next);
        ClimateLinks.forget();
        return next;
    }

    /** Checks only: the tree holds the right leaf. Would the rule have found the leaf this search ends on? */
    private static Object checked(Tree tree, Owed owed, Climate.TargetPoint point, Object metric) throws Throwable {
        drop(tree);
        Facts facts = facts(tree);
        long[] target = array(point);
        if (!facts.plain || !plain(metric, facts.root, target)) return NONE;
        Near s = new Near();
        Object last = tree.bons$last().get();
        scan(facts.root, target, last, s);
        Object real = after(last, s.leaf, s.n), rule = owed.then(s.leaf, s.n);
        if (rule == null) {
            PAID.increment();
            rule = after(resolve(tree, owed), s.leaf, s.n);
        } else if (rule instanceof Owed o) {
            KEPT.increment();
            boolean there = false;
            for (Object c : o.can) there |= c == real;
            rule = there ? resolve(tree, o) : o.can[0];
        } else {
            DROPPED.increment();
        }
        if (rule != real) wrong("a debt would have led to another climate entry (" + value(rule) + " instead of " + value(real) + ")");
        return NONE;
    }

    static void wrong(String what) {
        WRONG.increment();
        if (WRONG.sum() <= 20) LOGGER.error("Bons and Furious: vanilla_climate_search_trace: {}", what);
    }
}
