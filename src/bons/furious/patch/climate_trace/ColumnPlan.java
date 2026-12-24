package bons.furious.patch.climate_trace;

import bons.pure.terrain.ClimateLinks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * What a biome look-up answers at every height of one column, found with a few looks instead of one per height.
 *
 * <p>In a column only the climate depth changes with the height ({@link Chain}: the other five climate values read x and z only, and everything the mods put around the
 * climate trees reads x, z and the trees' answers; Alex's Caves also reads the depth, see below). Take two heights with climate depths d1 and d2 at which the same trees
 * gave the same nearest leaves S, where the leaves of one tree's S all begin and end at the same depth and no leaf of these trees begins or ends strictly between d1 and d2.
 * Then S is the same at every depth between them. Why: a leaf's squared distance is a constant for the other values plus the square p(d) of the distance from d to its depth
 * range, and between d1 and d2 each p is one of 0, (begin - d)^2 or (d - end)^2. Let A be a leaf of S and B another one, g(d) the distance of B minus that of A. When neither p
 * is 0 the squares of d cancel and g is linear; when only B's is 0, g is concave; when only A's is 0, g is monotone. In all three cases g is nowhere between d1 and d2 smaller
 * than at the smaller of its two ends, so a B that is farther at both ends is farther in between, and the leaves of S, having the same p, stay equally near. The first tree
 * asked therefore gives the same leaves, the code behind it takes the same way, and so on through every tree the look-up asks: the whole answer is the same.
 *
 * <p>So the plan looks at the top and the bottom of the column and splits the part between two looks only while a depth range begins or ends in it or the two differ. Open sky,
 * four fifths of a chunk, is one such part: no depth range begins above the ground.
 *
 * <p>Alex's Caves answers before the trees are asked, in a column of one of its cave biomes and from a certain climate depth on. The heights where it can do so are left to the
 * look-up itself (biome fill) or looked at one by one (structures).
 *
 * <p>Every look also shows the climate it was made with. A look whose depth is not the one computed for its height, or whose other five values are not the column's, makes the
 * whole plan {@link #odd}: then something is not as described above, and the caller asks as it always did.
 */
final class ColumnPlan {
    /** One answer of the look-up with the searches behind it; shared by all heights that have it. */
    static final class Answer {
        final Holder<Biome> biome;
        final Trace.Tree[] tree;
        /** S of each tree. */
        final Object[][] near;
        /** The leaf each tree would hold after this look-up if it were made now, or what it would owe then ({@link Trace.Owed}). */
        final Object[] leaf;
        /** The leaves of each S begin and end at the same depth: the rule above may use it. */
        private final boolean level;
        /** The leaves of each S have the same value: whichever of them the tree held before, the answer is this one. */
        final boolean firm;

        Answer(Holder<Biome> biome, Trace.Look k) throws Throwable {
            this.biome = biome;
            tree = new Trace.Tree[k.n];
            near = new Object[k.n][];
            leaf = new Object[k.n];
            boolean one = true, same = true;
            for (int i = 0; i < k.n; i++) {
                tree[i] = k.tree[i];
                leaf[i] = k.leaf[i];
                Object[] s = near[i] = k.near[i].copy();
                if (s.length > 1) {
                    Climate.Parameter range = Trace.depthRange(s[0]);
                    Object value = Trace.value(s[0]);
                    for (int j = 1; j < s.length; j++) {
                        Climate.Parameter r = Trace.depthRange(s[j]);
                        one &= r.f_186813_() == range.f_186813_() && r.f_186814_() == range.f_186814_();
                        same &= Trace.value(s[j]) == value;
                    }
                }
            }
            level = one;
            firm = same;
        }

        private boolean is(Holder<Biome> b, Trace.Look k) {
            if (b != biome || k.n != tree.length) return false;
            for (int i = 0; i < k.n; i++) {
                Trace.Near s = k.near[i];
                if (k.tree[i] != tree[i] || s.n != near[i].length) return false;
                for (int j = 0; j < s.n; j++) if (s.leaf[j] != near[i][j]) return false;
            }
            return true;
        }

        /** This look-up asks the tree. */
        boolean asks(Trace.Tree t) {
            for (Trace.Tree x : tree) if (x == t) return true;
            return false;
        }
    }

    private static final long UNSET = Long.MIN_VALUE;

    private final BiomeSource source;
    private final Climate.Sampler sampler;
    private final DensityFunction function;
    private final int x, z, bottom;
    private final float rare;
    private final long[] depth;
    private final Answer[] at;
    private final Predicate<Holder<Biome>> wanted;
    private final List<Answer> answers = new ArrayList<>(8);
    /** The climate of the first look that asked a tree. */
    private long[] column;
    /** A biome that was wanted was met; the plan ends there. */
    boolean met;
    /** The look-up did something this class does not expect; the plan is worth nothing. */
    boolean odd;
    int looks;

    /**
     * The column of quart (x, z) from quart height bottom to top. {@code rare}: from this climate depth on a mod can answer before the trees are asked (infinity: nowhere).
     * {@code wanted}: null = every height (those from {@code rare} on stay without an answer); else the plan ends as soon as one height has a wanted biome.
     */
    ColumnPlan(BiomeSource source, Climate.Sampler sampler, int x, int z, int bottom, int top, float rare, Predicate<Holder<Biome>> wanted) throws Throwable {
        this.source = source;
        this.sampler = sampler;
        this.x = x;
        this.z = z;
        this.bottom = bottom;
        this.rare = rare;
        this.wanted = wanted;
        function = sampler.f_207849_();
        int n = top - bottom + 1;
        depth = new long[n];
        Arrays.fill(depth, UNSET);
        at = new Answer[n];
        Trace.Look k = Trace.follow();
        try {
            for (int i = n - 1; i >= 0; i--) {
                if (isRare(i)) {
                    if (wanted != null && !look(k, i)) return;
                    continue;
                }
                int j = i;
                if (rare == Float.POSITIVE_INFINITY) j = 0;
                else while (j > 0 && !isRare(j - 1)) j--;
                if (!look(k, i) || j < i && (!look(k, j) || !between(k, j, i))) return;
                i = j;
            }
        } finally {
            k.close();
        }
    }

    /** The answer at this quart height, or null: it has to be looked up. */
    Answer at(int y) {
        return at[y - bottom];
    }

    /** Every different answer the plan met. */
    List<Answer> answers() {
        return answers;
    }

    private long depth(int i) {
        long d = depth[i];
        if (d == UNSET) depth[i] = d = Climate.m_186779_((float) ClimateLinks.depth(sampler, function, new DensityFunction.SinglePointContext(x << 2, bottom + i << 2, z << 2)));
        return d;
    }

    private boolean isRare(int i) {
        return rare != Float.POSITIVE_INFINITY && Climate.m_186796_(depth(i)) >= rare;
    }

    private boolean look(Trace.Look k, int i) throws Throwable {
        k.again();
        looks++;
        Holder<Biome> b = source.m_203407_(x, bottom + i, z, sampler);
        if (k.odd || k.asked != null && !expected(k.asked, i)) {
            odd = true;
            return false;
        }
        Answer a = null;
        for (Answer o : answers) {
            if (o.is(b, k)) {
                a = o;
                break;
            }
        }
        if (a == null) {
            answers.add(a = new Answer(b, k));
            if (wanted != null && wanted.test(b)) {
                met = true;
                return false;
            }
        }
        at[i] = a;
        return true;
    }

    /** The look-up asked about the depth of its height and the column's five other values. */
    private boolean expected(long[] asked, int i) {
        if (asked[4] != depth(i)) return false;
        if (column == null) {
            column = asked;
            return true;
        }
        for (int v = 0; v < asked.length; v++) if (v != 4 && asked[v] != column[v]) return false;
        return true;
    }

    /** Fills the heights strictly between two that were looked at. */
    private boolean between(Trace.Look k, int lo, int hi) throws Throwable {
        while (hi - lo > 1) {
            Answer a = at[lo], b = at[hi];
            long from = Math.min(depth(lo), depth(hi)), to = Math.max(depth(lo), depth(hi));
            if (a != b && from == to) {                          // the same climate and yet another answer: the look-up reads the height itself
                odd = true;
                return false;
            }
            long cut = cut(b, from, to, Long.MAX_VALUE);         // the first depth strictly between at which a leaf begins or ends
            if (a != b) cut = cut(a, from, to, cut);
            int m;
            if (cut != Long.MAX_VALUE) {
                m = hi - 1;                                      // depth falls with the height: down to the cut the upper look holds
                while (m > lo + 1 && depth(m - 1) <= cut) m--;
            } else if (a == b && a.level && inside(lo, hi, from, to)) {
                for (int i = lo + 1; i < hi; i++) at[i] = a;
                return true;
            } else {
                m = lo + hi >>> 1;
            }
            if (!look(k, m) || !between(k, m, hi)) return false;
            hi = m;
        }
        return true;
    }

    private static long cut(Answer a, long from, long to, long best) {
        for (Trace.Tree t : a.tree) {
            long[] breaks = Trace.facts(t).breaks;               // ascending
            int i = Arrays.binarySearch(breaks, from + 1);
            if (i < 0) i = -i - 1;
            if (i < breaks.length && breaks[i] < to && breaks[i] < best) best = breaks[i];
        }
        return best;
    }

    private boolean inside(int lo, int hi, long from, long to) {
        for (int i = lo + 1; i < hi; i++) if (depth(i) < from || depth(i) > to) return false;
        return true;
    }
}
