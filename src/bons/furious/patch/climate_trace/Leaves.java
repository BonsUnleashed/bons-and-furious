package bons.furious.patch.climate_trace;

import bons.pure.terrain.ClimateLinks;
import java.util.Arrays;

/**
 * Keeps the climate trees of this thread where the look-ups that are left out would have left them: after each of them every tree it asks holds the leaf the search would
 * have ended on ({@link Trace#after}). Written to the trees at once, so any other search of the thread finds them right; {@link #forget} after one.
 */
final class Leaves {
    private Trace.Tree[] tree = new Trace.Tree[4];
    /** What each of them holds: a leaf, or a {@link Trace.Owed}. */
    private Object[] leaf = new Object[4];
    private int n;

    /** The look-up with this answer is left out. */
    void after(ColumnPlan.Answer a) throws Throwable {
        boolean changed = false;
        for (int i = 0; i < a.tree.length; i++) {
            Trace.Tree t = a.tree[i];
            Object[] s = a.near[i];
            int j = 0;
            while (j < n && tree[j] != t) j++;
            if (j == n) {
                if (n == tree.length) {
                    tree = Arrays.copyOf(tree, n * 2);
                    leaf = Arrays.copyOf(leaf, n * 2);
                }
                Trace.Owed owed = Trace.owed(t);
                tree[n] = t;
                if (owed != null && owed.known) {                // checks only: the tree holds the right leaf
                    Trace.drop(t);
                    owed = null;
                }
                leaf[n++] = owed != null ? owed : t.bons$last().get();
            }
            if (leaf[j] instanceof Trace.Owed o) {
                leaf[j] = Trace.next(t, o, s, s.length);
                continue;
            }
            Object next = Trace.after(leaf[j], s, s.length);
            if (next != leaf[j]) {
                t.bons$last().set(leaf[j] = next);
                changed = true;
            }
        }
        if (changed) ClimateLinks.forget();
    }

    /** A look-up ran: the trees say what they hold. */
    void forget() {
        Arrays.fill(tree, 0, n, null);
        Arrays.fill(leaf, 0, n, null);
        n = 0;
    }
}
