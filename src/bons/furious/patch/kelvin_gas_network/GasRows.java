package bons.furious.patch.kelvin_gas_network;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.valkyrienskies.kelvin.api.GasType;

/**
 * The gases of the pipe networks as small numbers, their constants in arrays, and the orders in which Kelvin's hash maps
 * hand them out.
 *
 * Kelvin adds up gas masses by walking through HashMaps. The sum of three doubles depends on their order in the last
 * bits, so an array version that is to give the same bits has to walk in the same order. That order follows from the hash
 * codes, the order of insertion and the size of the map, none of which change for the same sequence of gases. So every
 * sequence that occurs is kept once (a Row), and its orders are read off real HashMaps the first time they are needed.
 */
final class GasRows {
    /** gases are bits of a long */
    static final int MOST_GASES = 60;
    /** sequences and their weighed walks kept before the table starts over (there are a handful in practice) */
    static final int MOST_ROWS = 20000;

    private GasType[] registry = new GasType[0];
    private boolean usable;
    private final HashMap<GasType, Integer> ids = new HashMap<>();
    int count;
    private int rows;
    Row root = new Row(new int[0]);

    /** the gas itself; for a registered gas the registry's own object, which is what Kelvin puts into the maps */
    final GasType[] type = new GasType[MOST_GASES];
    /** specific heat / adiabatic index */
    final double[] capacity = new double[MOST_GASES];
    /** gas constant from both */
    final double[] constant = new double[MOST_GASES];
    /** specific heat at constant pressure and at constant volume, per kilogram and kelvin */
    final double[] cp = new double[MOST_GASES], cv = new double[MOST_GASES];
    final double[] viscosity = new double[MOST_GASES], sutherland = new double[MOST_GASES], conductivity = new double[MOST_GASES];
    /** bits of the registered gases */
    long registered;

    /** Takes over the gas registry when it changed. False: two entries are the same gas (Kelvin then counts it twice; not modelled). */
    boolean prepare(Collection<GasType> now) {
        boolean same = now.size() == this.registry.length;
        if (same) {
            int i = 0;
            for (GasType g : now) if (this.registry[i++] != g) {
                same = false;
                break;
            }
        }
        if (same && this.count <= MOST_GASES - 8 && this.rows < MOST_ROWS) return this.usable;
        this.ids.clear();
        this.count = 0;
        this.rows = 0;
        this.registered = 0;
        this.root = new Row(new int[0]);
        this.registry = now.toArray(new GasType[0]);
        this.usable = false;
        if (this.registry.length > MOST_GASES - 8) return false;
        for (GasType g : this.registry) {
            if (g == null || this.ids.containsKey(g)) return false;
            this.registered |= 1L << this.id(g);
        }
        return this.usable = true;
    }

    /** The number of a gas; -1 when there is no room for another one. */
    int id(GasType g) {
        Integer known = this.ids.get(g);
        if (known != null) return known;
        int i = this.count;
        if (i >= MOST_GASES) return -1;
        this.count++;
        this.ids.put(g, i);
        this.type[i] = g;
        this.capacity[i] = g.getSpecificHeatCapacity() / g.getAdiabaticIndex();
        double heat = g.getSpecificHeatCapacity() / g.getAdiabaticIndex() * 1000.0;
        this.constant[i] = (g.getAdiabaticIndex() - 1.0) * heat;
        this.cp[i] = g.getSpecificHeatCapacity() * 1000.0;
        this.cv[i] = this.cp[i] / g.getAdiabaticIndex();
        this.viscosity[i] = g.getViscosity();
        this.sutherland[i] = g.getSutherlandConstant();
        this.conductivity[i] = g.getThermalConductivity();
        return i;
    }

    /** A sequence of different gases: the walk through a map, or the order in which gases were put into an empty one. */
    final class Row {
        final int[] gases;
        private Row[] next;
        private int[] copied, fresh, freshPlaces, inRegistry;
        private HashMap<Long, int[]> weighed;
        private int[] weighedAll, copyWeighedAll;

        Row(int[] gases) {
            this.gases = gases;
        }

        /** This sequence and one more gas. */
        Row with(int gas) {
            Row[] n = this.next;
            if (n == null) n = this.next = new Row[MOST_GASES];
            Row r = n[gas];
            if (r == null) {
                int[] more = java.util.Arrays.copyOf(this.gases, this.gases.length + 1);
                more[this.gases.length] = gas;
                r = n[gas] = new Row(more);
                GasRows.this.rows++;
            }
            return r;
        }

        /** The walk through new HashMap(map), where the walk through map is this sequence. */
        int[] copied() {
            if (this.copied == null) {
                Map<GasType, Double> map = new LinkedHashMap<>();
                for (int g : this.gases) map.put(GasRows.this.type[g], 0.0);
                this.copied = this.walk(new HashMap<>(map));
                if (java.util.Arrays.equals(this.copied, this.gases)) this.copied = this.gases;     // the same array: nothing to add up twice
            }
            return this.copied;
        }

        /** The walk through a new HashMap() filled in this sequence. */
        int[] fresh() {
            if (this.fresh == null) {
                Map<GasType, Double> map = new HashMap<>();
                for (int g : this.gases) map.put(GasRows.this.type[g], 0.0);
                this.fresh = this.walk(map);
            }
            return this.fresh;
        }

        /** fresh() as places in this sequence. */
        int[] freshPlaces() {
            if (this.freshPlaces == null) {
                int[] f = this.fresh(), p = new int[f.length];
                for (int i = 0; i < f.length; i++) for (int j = 0; j < f.length; j++) if (this.gases[j] == f[i]) p[i] = j;
                this.freshPlaces = p;
            }
            return this.freshPlaces;
        }

        /** The registered gases of this sequence in the registry's order. */
        int[] inRegistry() {
            if (this.inRegistry == null) {
                int n = 0;
                int[] r = new int[this.gases.length];
                for (GasType g : GasRows.this.registry) {
                    int id = GasRows.this.id(g);
                    for (int mine : this.gases) if (mine == id) r[n++] = id;
                }
                this.inRegistry = java.util.Arrays.copyOf(r, n);
            }
            return this.inRegistry;
        }

        /**
         * The walk of Kelvin's weighted averages (viscosity, heat conductivity): the gases with a mass other than 0 go
         * into a new map in the walk of the map given, and from there into a second one, which is walked.
         *   without: bits of the gases with a mass of 0; copy: the map given is a copied() one
         */
        int[] weighed(long without, boolean copy) {
            if (without == 0L) {
                int[] all = copy ? this.copyWeighedAll : this.weighedAll;
                if (all == null) {
                    all = this.weigh(0L, copy);
                    if (copy) this.copyWeighedAll = all; else this.weighedAll = all;
                }
                return all;
            }
            if (this.weighed == null) this.weighed = new HashMap<>();
            return this.weighed.computeIfAbsent(copy ? without | 1L << 63 : without, k -> {
                GasRows.this.rows++;
                return this.weigh(without, copy);
            });
        }

        private int[] weigh(long without, boolean copy) {
            Map<GasType, Double> first = new HashMap<>(), second = new HashMap<>();
            for (int g : copy ? this.copied() : this.gases) if ((without >>> g & 1L) == 0L) first.put(GasRows.this.type[g], 0.0);
            for (GasType g : first.keySet()) second.put(g, 0.0);
            return this.walk(second);
        }

        private int[] walk(Map<GasType, Double> map) {
            List<GasType> order = new ArrayList<>(map.keySet());
            int[] r = new int[order.size()];
            for (int i = 0; i < r.length; i++) r[i] = GasRows.this.id(order.get(i));
            return r;
        }
    }
}
