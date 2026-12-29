package bons.furious.patch.climate_trace;

import java.util.Arrays;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

/**
 * Look-ups of one biome source that a thread leaves out, in the order it would have made them (base of lithostitched_jigsaw_biome_first and
 * yungscavebiomes_frosted_fluid_places).
 *
 * <p>Ported to 1.21.1: only the names of what can answer "ask another tree" differ (TerraBlender's regions; Blueprint's slices are not followed here).
 *
 * <p>Every climate tree such a look-up can ask is noted with what it held before the first of them. From then on the thread owes it the leaf the last of them would have left
 * ({@link Trace.Owed}). When that has to be known, it is found from the end: back from the last of these look-ups to one that asked the tree and had a single nearest leaf (or
 * ties that all lead to the same leaf), then through the ties behind it. That is a look or two, except inside a tie that covers all the places.
 *
 * <p>Which trees a look-up asks can depend on the answer of a tree it asked before ("deferred"), and that answer on what the tree held, where entries of
 * different biomes are equally near. Such a place cannot be judged from S alone; then the look-ups up to it are followed from the first, every tree with what it held. The same goes
 * for a look-up that asks a tree with another distance than Minecraft's, which has no S ({@link Trace.Look#odd}).
 */
abstract class Places extends Trace.Skip {
    /** Trees gone back for / looks made for it / times all look-ups were followed from the first. */
    static final LongAdder SETTLED = new LongAdder(), LOOKS = new LongAdder(), FORWARD = new LongAdder();
    /** A debt behind a debt: what that adds to {@link #cost}, so that there are never more than a few dozen in a row. */
    private static final int LINK = 512;
    private static final String OTHER = "a look-up asked another climate tree than it can ask";
    /** A look-up asked a tree it could not ask, or a tree in a way that is dear to follow: nothing more is left out. */
    static volatile boolean broken;

    final BiomeSource source;
    final Climate.Sampler sampler;
    private final Trace.Owed debt = new Trace.Owed(this, null, false);
    private Trace.Tree[] tree = new Trace.Tree[4];
    /** The number of the first look-up that can have asked the tree since it held ... */
    private int[] from = new int[4];
    /** ... this: a leaf, null (none yet), or an older {@link Trace.Owed}. */
    private Object[] held = new Object[4];
    private int notes;
    /** The dearest of the older debts. */
    private int older;

    Places(BiomeSource source, Climate.Sampler sampler) {
        this.source = source;
        this.sampler = sampler;
    }

    /** How many look-ups were left out so far. */
    abstract int count();

    /** Makes the look-up with this number. */
    abstract void look(int i) throws Throwable;

    /** The trees it can ask, a bit each. */
    abstract long asks(int i);

    /** The bit of this tree; 0: not one of them. */
    abstract long bit(Trace.Tree t);

    /** What has to be known before the look-ups can be made, and is none itself. */
    void ready() {
    }

    // ------------------------------------------------------------------------------------------------- notes

    /** The look-up with number i is the next one that can ask this tree: notes, and returns, what the tree holds. */
    final Object note(Trace.Tree t, int i) throws Throwable {
        Trace.Owed old = Trace.owed(t);
        if (old != null && old.known) old = null;                // checks only: the tree holds the right leaf
        if (old != null && old.skip.cost() > Trace.Owed.FAR) {
            Trace.pay(t, old);
            old = null;
        }
        if (old != null) {
            old = old.frozen();
            if (!(old.skip instanceof Mark m) || m.places != this) older = Math.max(older, old.skip.cost() + LINK);
        }
        if (notes == tree.length) {
            tree = Arrays.copyOf(tree, notes * 2);
            from = Arrays.copyOf(from, notes * 2);
            held = Arrays.copyOf(held, notes * 2);
        }
        tree[notes] = t;
        from[notes] = i;
        return held[notes++] = old == null ? t.bons$last().get() : old;
    }

    /** The look-up with number i is left out: every one of these trees is owed the leaf it would have left there. */
    final void owe(Trace.Tree[] trees, long asks, int i) throws Throwable {
        for (long b = asks; b != 0; b &= b - 1) {
            Trace.Tree t = trees[Long.numberOfTrailingZeros(b)];
            if (Trace.owed(t) == debt) continue;
            note(t, i);
            Trace.owe(t, debt);
        }
    }

    // ------------------------------------------------------------------------------------------------- the leaf they would have left

    @Override
    final int cost() {
        return count() * price() + older;
    }

    /** What one of them costs, in look-ups. */
    int price() {
        return 1;
    }

    @Override
    final Object back(Trace.Tree t, Trace.Ties ties) throws Throwable {
        SETTLED.increment();
        ready();
        return back(t, ties, count(), notes);
    }

    /** From the look-up before number {@code end}, with the first {@code notes} notes. */
    private Object back(Trace.Tree t, Trace.Ties ties, int end, int notes) throws Throwable {
        int n = notes - 1;
        while (n >= 0 && tree[n] != t) n--;
        if (n < 0) {
            strange("a climate tree is owed that was not noted");
            return t.bons$last().get();
        }
        long bit = bit(t);
        for (int i = end - 1; i >= from[n]; i--) {
            if ((asks(i) & bit) == 0) continue;
            if (!met(t, i, ties)) {
                while (notes > 0 && from[notes - 1] > i) notes--;
                return forward(t, i + 1, notes);
            }
            if (ties.decided) return null;
        }
        return held[n];
    }

    /** Tells S of this tree at the look-up with number i, if it asks the tree there. False: S does not say what the look-up leaves there, or whether it asks depends on what other trees held. */
    private boolean met(Trace.Tree t, int i, Trace.Ties ties) throws Throwable {
        Trace.Look k = Trace.blind();
        try {
            LOOKS.increment();
            look(i);
            if (k.odd) return false;
            long can = asks(i);
            int at = k.find(t);
            for (int j = 0; j < k.n; j++) {
                if ((bit(k.tree[j]) & can) == 0) strange(OTHER);
                if (Trace.firm(k.near[j])) continue;
                if (at < 0 || at > j) return false;              // behind this tree the look-up goes one of several ways, and this one need not be the one it would have gone
                break;
            }
            if (at >= 0) ties.met(k.near[at].leaf, k.near[at].n);
            return true;
        } finally {
            k.close();
        }
    }

    /** Follows the look-ups before number {@code end} from the first one, in their order. What the tree holds then. */
    private Object forward(Trace.Tree t, int end, int notes) throws Throwable {
        FORWARD.increment();
        Trace.Look k = Trace.blind();
        try {
            for (int i = 0, n = 0; i < end; i++) {
                for (; n < notes && from[n] == i; n++) {
                    Object h = held[n];
                    if (h instanceof Trace.Owed o && o.skip instanceof Mark m && m.places == this) {       // what the searches since made of the leaf this list had left: that one is known here
                        h = k.leaf[k.find(tree[n])];
                        if (h instanceof Trace.Owed older) h = Trace.resolve(tree[n], older);
                        h = o.through(h);
                    }
                    k.holds(tree[n], h);
                }
                k.next();
                LOOKS.increment();
                look(i);
                long can = asks(i);
                for (int j = 0; j < k.n; j++) if (k.asked(j) && (bit(k.tree[j]) & can) == 0) strange(OTHER);
                if (k.odd) odd();
            }
            return k.leaf[k.find(t)];
        } finally {
            k.close();
        }
    }

    /** Nothing is wrong, but every debt is found out from its first look-up on: too dear to go on with. */
    private static void odd() {
        if (!broken) Trace.LOGGER.info("Bons and Furious: vanilla_climate_search_trace: no more look-ups are left out at known places in this run (a climate tree was asked in another way than Minecraft does it)");
        broken = true;
    }

    private static void strange(String what) {
        Trace.wrong(what + "; no more look-ups are left out in this run");
        broken = true;
    }

    /** A list a thread goes on writing: the look-ups in it so far. */
    final Trace.Skip mark() {
        return new Mark(this, count(), notes, cost());
    }

    private static final class Mark extends Trace.Skip {
        private final Places places;
        private final int end, notes, cost;

        Mark(Places places, int end, int notes, int cost) {
            this.places = places;
            this.end = end;
            this.notes = notes;
            this.cost = cost;
        }

        @Override
        Object back(Trace.Tree t, Trace.Ties ties) throws Throwable {
            SETTLED.increment();
            places.ready();
            return places.back(t, ties, end, notes);
        }

        @Override
        int cost() {
            return cost;
        }
    }

    // ------------------------------------------------------------------------------------------------- checks

    /** The look-ups that were left out were made as well: every tree they can ask must hold the leaf this class finds. Null, or what is wrong. */
    final String check(Trace.Tree[] trees, long asks) throws Throwable {
        for (long b = asks; b != 0; b &= b - 1) {
            Trace.Tree t = trees[Long.numberOfTrailingZeros(b)];
            Object real = t.bons$last().get(), found = Trace.resolve(t, debt);
            if (real != found) return "a climate tree left at entry " + (real == null ? null : Trace.value(real)) + " and not at " + (found == null ? null : Trace.value(found));
        }
        return null;
    }

    /** The trees asked while this look was open, as bits; {@link Routes#UNKNOWN}: another tree among them. */
    final long asked(Trace.Look k) {
        long bits = 0;
        for (int i = 0; i < k.n; i++) {
            long b = bit(k.tree[i]);
            if (b == 0) return Routes.UNKNOWN;
            bits |= b;
        }
        return bits;
    }
}
