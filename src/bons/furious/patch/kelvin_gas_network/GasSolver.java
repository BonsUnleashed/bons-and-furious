package bons.furious.patch.kelvin_gas_network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.util.Mth;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.valkyrienskies.kelvin.api.DuctEdge;
import org.valkyrienskies.kelvin.api.DuctNetwork;
import org.valkyrienskies.kelvin.api.DuctNode;
import org.valkyrienskies.kelvin.api.DuctNodePos;
import org.valkyrienskies.kelvin.api.GasType;
import org.valkyrienskies.kelvin.api.NodeBehaviorType;
import org.valkyrienskies.kelvin.api.edges.ApertureEdge;
import org.valkyrienskies.kelvin.api.edges.FilteredEdge;
import org.valkyrienskies.kelvin.api.edges.OneWayEdge;
import org.valkyrienskies.kelvin.api.edges.PumpEdge;
import org.valkyrienskies.kelvin.api.edges.SmartEdge;
import org.valkyrienskies.kelvin.api.nodes.TankDuctNode;
import org.valkyrienskies.kelvin.impl.DuctNetworkServer;
import org.valkyrienskies.kelvin.impl.DuctNodeInfo;
import org.valkyrienskies.kelvin.impl.registry.GasTypeRegistry;
import org.valkyrienskies.kelvin.util.GasPhysics;

/**
 * Bons and Furious switch kelvin_gas_solver (Kelvin 0.5.0, the gas network library inside Clockwork 0.5.6; server side;
 * since 1.1.5): the flow of gas and heat through ducts, tanks and pumps for one tick.
 *
 * What Kelvin does (JacobiSolver.step). Ten rounds per tick and dimension, each over the whole network: every node's state
 * is copied into new maps; for every connection the mass, heat capacity, gas constant, viscosity, pressure and heat
 * conductivity of both ends are added up again from those maps, although they are the same for all connections of a node;
 * the wanted flows are then scaled to what a node has. The part per connection runs twice with the same input and both
 * results are added.
 *
 * What this does. The same rounds with the same arithmetic in the same order, on arrays: what belongs to a node is
 * computed once per node and round, the second pass over the connections adds the first pass' numbers again, and the maps are
 * read at the start and written at the end (gases that appear or vanish in between are put and removed at once, in the
 * original order, so the maps keep the same walk). Every sum runs in the order in which Kelvin's own maps would be walked
 * (GasRows), so that all results are equal to the last bit.
 *
 * Whatever this does not model is left to Kelvin's own code before anything is changed: networks with more than 60 gases, a
 * gas registered twice, one connection object under two keys, connection classes with an equals() of their own, a tank without
 * a size.
 *
 * -Dbons_and_furious.kelvinGasSolver=false switches it off at run time, -Dbons_and_furious.kelvinGasSolver.verify=true
 * computes every step both ways on copies and compares all bits (GasCheck; verification runs only).
 */
public final class GasSolver {
    static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "kelvin_gas_solver";
    /** not final: a harness compares both ways in one run */
    static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.kelvinGasSolver", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.kelvinGasSolver.verify");
    private static boolean announced;
    /** ticks left to Kelvin's own method */
    static long left;

    private static final double COLDEST = 1.0E-4;
    private static final double ROOM = 273.15;

    /** one for every thread that computes networks (the server thread) */
    private static final ThreadLocal<GasSolver> KEPT = ThreadLocal.withInitial(GasSolver::new);

    private final GasRows gases = new GasRows();
    private final HashMap<Class<?>, Boolean> plain = new HashMap<>();
    private final ArrayList<double[][]> rooms = new ArrayList<>();
    private Node[] nodes = new Node[0];
    private int nodeCount;
    private Edge[] edges = new Edge[0];
    private int edgeCount;
    /** a step is running; one inside another (none is known) goes to Kelvin's own method */
    private boolean busy;

    /**
     * This thread's solver, with the tables and arrays it keeps between ticks. They cannot live in Kelvin's own object: Clockwork
     * makes a new JacobiSolver every time it asks for its networks, so that object is gone after one tick.
     */
    public static GasSolver kept() {
        return KEPT.get();
    }

    /** One tick of the network. False: nothing was done, Kelvin's own method has to run. */
    public boolean step(DuctNetwork<?> network, int rounds) {
        if (!enabled || rounds < 1 || this.busy) return false;
        this.busy = true;
        try {
            if (!this.read(network)) {
                if (left++ == 0) LOGGER.info("Bons and Furious: {} leaves a gas network to Kelvin's own method (not modelled)", KEY);
                return false;
            }
            if (!announced) {
                announced = true;
                LOGGER.info("Bons and Furious: {} applies (gas networks: node values once per round, on arrays){}", KEY, VERIFY ? " - verification on" : "");
            }
            try {
                double time = 0.05 / rounds;
                for (int round = 1; round <= rounds; round++) this.round(time, round == 1);
            } finally {
                for (int i = 0; i < this.nodeCount; i++) this.nodes[i].write();
                for (int i = 0; i < this.edgeCount; i++) this.edges[i].edge.setCurrentFlowRate(this.edges[i].flow);
            }
            return true;
        } finally {
            this.nodes = new Node[0];
            this.edges = new Edge[0];
            this.busy = false;
        }
    }

    /* ---------------------------------------------------------------- the network */

    private boolean read(DuctNetwork<?> network) {
        boolean testing = network instanceof DuctNetworkServer s && s.isTestingEnvironment();
        if (!this.gases.prepare(testing ? GasTypeRegistry.INSTANCE.getDEBUG_REGISTRY().values() : GasTypeRegistry.INSTANCE.getGAS_TYPES().values())) return false;
        HashMap<DuctNodePos, DuctNode> nodes = network.getNodes();
        HashMap<DuctNodePos, DuctNodeInfo> infos = network.getNodeInfo();
        HashSet<DuctNodePos> unloaded = network.getUnloadedNodes();

        // look at everything first: a network that is not modelled must be untouched when Kelvin's own method takes over
        int missing = 0;
        for (Map.Entry<DuctNodePos, DuctNode> e : nodes.entrySet()) {
            DuctNode node = e.getValue();
            if (node == null) return false;
            DuctNodeInfo info = infos.get(e.getKey());
            if (info == null) {
                if (unloaded.contains(e.getKey())) continue;
                missing++;
            }
            if ((info == null ? node.getBehavior() : info.getNodeType()) == NodeBehaviorType.TANK && !(node instanceof TankDuctNode)) return false;
        }
        Map<Pair<DuctNodePos, DuctNodePos>, DuctEdge> all = new LinkedHashMap<>();
        IdentityHashMap<DuctEdge, Boolean> once = new IdentityHashMap<>();
        for (Map.Entry<Pair<DuctNodePos, DuctNodePos>, DuctEdge> e : network.getEdges().entrySet()) {
            DuctEdge edge = e.getValue();
            if (edge.getUnloaded()) continue;
            if (once.put(edge, Boolean.TRUE) != null || !this.plain(edge.getClass())) return false;
            all.put(e.getKey(), edge);
        }
        HashMap<DuctNodePos, Node> states = new HashMap<>(infos.size() * 2 + missing * 2 + 16);
        this.nodes = new Node[infos.size() + missing];
        this.nodeCount = 0;
        for (Map.Entry<DuctNodePos, DuctNodeInfo> e : infos.entrySet()) {
            DuctNode node = nodes.get(e.getKey());
            if (node == null) continue;
            Node n = new Node(node, e.getValue(), !unloaded.contains(e.getKey()), this.room(this.nodeCount));
            if (!n.read()) return false;
            this.nodes[this.nodeCount++] = n;
            states.put(e.getKey(), n);
        }
        if (missing > 0) {                              // the same new states in the same order
            for (Map.Entry<DuctNodePos, DuctNode> e : nodes.entrySet()) {
                if (unloaded.contains(e.getKey()) || infos.get(e.getKey()) != null) continue;
                DuctNode node = e.getValue();
                DuctNodeInfo info = new DuctNodeInfo(node.getBehavior(), ROOM, 0.0, new HashMap<>(), node.getVolume(), 0, 0.0, 0.0, 0.0, 0.0, 300.0);
                infos.put(e.getKey(), info);
                Node n = new Node(node, info, true, this.room(this.nodeCount));
                n.read();
                n.justMade = true;
                this.nodes[this.nodeCount++] = n;
                states.put(e.getKey(), n);
            }
        }
        HashMap<Pair<DuctNodePos, DuctNodePos>, DuctEdge> walk = new HashMap<>(all);       // Kelvin walks through this copy; sums depend on its order
        this.edges = new Edge[walk.size()];
        this.edgeCount = 0;
        for (DuctEdge edge : walk.values()) this.edges[this.edgeCount++] = new Edge(edge, states.get(edge.getNodeA()), states.get(edge.getNodeB()));
        return true;
    }

    /** The arrays of the i-th node, kept between ticks. What is in them is never read before it is written. */
    private double[][] room(int i) {
        int size = Math.min(GasRows.MOST_GASES, this.gases.count + 8);
        if (i < this.rooms.size() && this.rooms.get(i)[0].length >= size) return this.rooms.get(i);
        double[][] room = new double[6][Math.min(GasRows.MOST_GASES, size + 8)];
        if (i < this.rooms.size()) this.rooms.set(i, room);
        else this.rooms.add(room);
        return room;
    }

    /** True for connection classes that are compared by identity, as all of Kelvin's and Clockwork's are. */
    private boolean plain(Class<?> c) {
        Boolean known = this.plain.get(c);
        if (known == null) {
            try {
                known = c.getMethod("hashCode").getDeclaringClass() == Object.class && c.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
            } catch (ReflectiveOperationException e) {
                known = false;
            }
            this.plain.put(c, known);
        }
        return known;
    }

    /** Kotlin's coerceAtLeast: NaN stays NaN. */
    private static double atLeast(double value, double least) {
        return value < least ? least : value;
    }

    private static double atMost(double value, double most) {
        return value > most ? most : value;
    }

    /* ---------------------------------------------------------------- one node */

    private final class Node {
        final DuctNode node;
        final DuctNodeInfo info;
        final boolean loaded;
        boolean justMade;
        final double nodeVolume, wallConductivity, wallCapacity, size;
        final HashMap<GasType, Double> map;
        /** the walk through the node's map, its entries in that order, the masses by gas number */
        GasRows.Row row;
        Map.Entry<GasType, Double>[] entries;
        final double[] mass, share, ownCopyShare, want, scale, delta;
        long present, zero;
        boolean changed;

        double totalVolume, temperature, pressure, energy, wall, volumeChange, previousVolumeChange, previousPressure;

        /** from the masses, in the walk of the node's map */
        double total, capacity, constant;
        /** from the masses, in the walk of the copy Kelvin makes of it */
        double copyTotal, copyCapacity, copyConstant, gamma, chokeOf = Double.NaN, choke;
        double[] copyShare;
        int[] weighed, copyWeighed;

        /** this round, for the connections */
        double volume, t, p, viscosity, conductivity, density, chokeRoot;
        boolean chokes;
        GasRows.Row wantRow, deltaRow;
        long wanted, moved;
        double nodeScale, deltaEnergy;

        Node(DuctNode node, DuctNodeInfo info, boolean loaded, double[][] room) {
            this.mass = room[0];
            this.share = room[1];
            this.ownCopyShare = room[2];
            this.want = room[3];
            this.scale = room[4];
            this.delta = room[5];
            this.node = node;
            this.info = info;
            this.loaded = loaded;
            this.nodeVolume = node.getVolume();
            this.wallConductivity = node.getHeatConductivity();
            this.wallCapacity = node.getHeatCapacity();
            this.size = info.getNodeType() == NodeBehaviorType.TANK ? ((TankDuctNode) node).getSize() : 1.0;
            this.map = info.getCurrentGasMasses();
        }

        /** False: a gas without a number. */
        boolean read() {
            DuctNodeInfo i = this.info;
            this.totalVolume = i.getTotalVolume();
            this.temperature = i.getCurrentTemperature();
            this.pressure = i.getCurrentPressure();
            this.energy = i.getCurrentEnergy();
            this.wall = i.getWallTemperature();
            this.volumeChange = i.getVolumeChange();
            this.previousVolumeChange = i.getPreviousVolumeChange();
            this.previousPressure = i.getPreviousPressure();
            if (!this.walk()) return false;
            for (int k = 0; k < this.row.gases.length; k++) {
                Double m = this.entries[k].getValue();
                if (m == null) return false;
                this.mass[this.row.gases[k]] = m;
            }
            this.add();
            return true;
        }

        /** Reads the order of the map (not the masses). */
        @SuppressWarnings("unchecked")
        private boolean walk() {
            GasRows.Row r = GasSolver.this.gases.root;
            this.entries = new Map.Entry[this.map.size()];
            this.present = 0L;
            int k = 0;
            for (Map.Entry<GasType, Double> e : this.map.entrySet()) {
                int id = GasSolver.this.gases.id(e.getKey());
                if (id < 0 || id >= this.mass.length) return false;
                r = r.with(id);
                this.present |= 1L << id;
                this.entries[k++] = e;
            }
            this.row = r;
            return true;
        }

        void write() {
            DuctNodeInfo i = this.info;
            i.setTotalVolume(this.totalVolume);
            i.setCurrentTemperature(this.temperature);
            i.setCurrentPressure(this.pressure);
            i.setCurrentEnergy(this.energy);
            i.setWallTemperature(this.wall);
            i.setPreviousVolumeChange(this.previousVolumeChange);
            i.setPreviousPressure(this.previousPressure);
            if (this.changed) for (int k = 0; k < this.row.gases.length; k++) this.entries[k].setValue(this.mass[this.row.gases[k]]);
        }

        /** Everything that follows from the masses alone. */
        private void add() {
            GasRows g = GasSolver.this.gases;
            int[] order = this.row.gases;
            double[] mass = this.mass;
            this.zero = 0L;
            double sum = 0.0, capacity = 0.0;
            for (int id : order) {
                double m = mass[id];
                sum += m;
                capacity += m * g.capacity[id] * 1000.0;
                if (m == 0.0) this.zero |= 1L << id;
            }
            this.total = sum;
            this.capacity = capacity;
            this.constant = this.constant(order, sum);
            this.weighed = this.row.weighed(this.zero, false);
            for (int id : this.weighed) this.share[id] = mass[id] / sum;

            int[] copy = this.row.copied();
            if (copy == order) {                         // the same walk: the same numbers
                this.copyWeighed = this.weighed;
                this.copyShare = this.share;
                this.copyTotal = sum;
                this.copyCapacity = capacity;
                this.copyConstant = this.constant;
            } else {
                sum = 0.0;
                capacity = 0.0;
                for (int id : copy) {
                    sum += mass[id];
                    capacity += mass[id] * g.capacity[id] * 1000.0;
                }
                this.copyTotal = sum;
                this.copyCapacity = capacity;
                this.copyConstant = this.constant(copy, sum);
                this.copyWeighed = this.row.weighed(this.zero, true);
                this.copyShare = this.ownCopyShare;
                for (int id : this.copyWeighed) this.copyShare[id] = mass[id] / sum;
            }
            this.gamma = this.gamma(copy, sum);
        }

        private double constant(int[] order, double sum) {
            if (sum <= 1.0E-12) return 0.0;
            double r = 0.0;
            for (int id : order) {
                double m = this.mass[id];
                if (m <= 0.0) continue;
                r += m / sum * GasSolver.this.gases.constant[id];
            }
            return r;
        }

        private double gamma(int[] order, double sum) {
            if (sum <= 1.0E-12) return 1.4;
            double cp = 0.0, cv = 0.0;
            for (int id : order) {
                double m = this.mass[id];
                if (m <= 0.0) continue;
                double y = m / sum;
                cp += y * GasSolver.this.gases.cp[id];
                cv += y * GasSolver.this.gases.cv[id];
            }
            return cv > 1.0E-12 ? cp / cv : 1.4;
        }

        private double pressure(double sum, double constant, double volume, double t) {
            if (sum <= 1.0E-12 || volume <= 0.0) return 0.0;
            double warm = atLeast(t, COLDEST);
            return sum / volume * constant * warm;
        }

        private double conductivity(double sum, int[] order, double[] share, double t) {
            if (sum == 0.0) return 0.0;
            double c = 0.0;
            for (int id : order) c += share[id] * GasSolver.this.gases.conductivity[id] * (t / 300.0);
            return c;
        }

        private double viscosity(double sum, int[] order, double[] share, double t) {
            if (sum == 0.0) return 0.0;
            GasRows g = GasSolver.this.gases;
            double v = 0.0;
            for (int id : order) v += share[id] * (g.viscosity[id] * (t / ROOM) * ((ROOM + g.sutherland[id]) / (t + g.sutherland[id])));
            return v;
        }

        /** Work done by a changing volume, and heat between the gas and the walls. */
        void own(double time) {
            double volume = this.nodeVolume + this.volumeChange;
            this.totalVolume = volume;
            double t = this.capacity > 1.0E-12 ? atLeast(this.energy / this.capacity, COLDEST) : ROOM;
            double p = this.pressure(this.total, this.constant, volume, t) / this.size;
            double grown = this.volumeChange - this.previousVolumeChange;
            double between = this.energy - p * grown;
            double tBetween = atLeast(between / this.capacity, COLDEST);
            double pBetween = this.pressure(this.total, this.constant, volume, tBetween) / this.size;
            this.previousVolumeChange = this.volumeChange;
            this.pressure = pBetween;
            this.energy = this.energy - 0.5 * (pBetween + p) * grown;
            this.temperature = atLeast(this.energy / this.capacity, COLDEST);
            double gas = this.conductivity(this.total, this.weighed, this.share, this.temperature);
            double both = gas > 1.0E-4 && this.wallConductivity > 1.0E-4 ? gas * this.wallConductivity / (gas + this.wallConductivity) : 0.0;
            double heat = (this.temperature - this.wall) * time * both;
            if (!(this.total > 1.0E-4)) return;
            this.energy = this.energy - heat;
            this.wall = this.wall + heat / this.wallCapacity;
            this.temperature = atLeast(this.energy / this.capacity, COLDEST);
        }

        /** What the connections of this round see. */
        void look() {
            this.volume = this.nodeVolume + this.volumeChange;
            double t = this.capacity > 1.0E-12 ? atLeast(this.energy / this.capacity, COLDEST) : ROOM;
            if (!(this.energy <= 1.0E-4 && t == ROOM)) t = atLeast(this.energy / this.copyCapacity, COLDEST);
            this.t = t;
            this.viscosity = this.viscosity(this.copyTotal, this.copyWeighed, this.copyShare, t);
            this.p = this.pressure(this.copyTotal, this.copyConstant, this.volume, t) / this.size;
            this.conductivity = this.conductivity(this.copyTotal, this.copyWeighed, this.copyShare, t);
            this.density = this.copyTotal / this.volume;
            this.chokes = !(this.p <= 0.0) && !(this.copyConstant <= 1.0E-12) && !(this.gamma <= 1.0);
            if (this.chokes) {
                double g = this.gamma;
                if (g != this.chokeOf) {
                    this.choke = Math.pow(2.0 / (g + 1.0), (g + 1.0) / (2.0 * (g - 1.0)));
                    this.chokeOf = g;
                }
                this.chokeRoot = Math.sqrt(g / (this.copyConstant * atLeast(t, COLDEST)));
            }
            this.wantRow = this.deltaRow = GasSolver.this.gases.root;
            this.wanted = this.moved = 0L;
            this.deltaEnergy = 0.0;
        }

        /** The most a node can give through an opening of this radius (flow at the speed of sound). */
        double most(double radius) {
            if (!this.chokes) return 0.0;
            double area = Math.PI * radius * radius;
            return 0.8 * area * this.p * this.chokeRoot * this.choke;
        }

        void want(int gas, double dm) {
            if ((this.wanted >>> gas & 1L) == 0L) {
                this.wanted |= 1L << gas;
                this.wantRow = this.wantRow.with(gas);
                this.want[gas] = 0.0 + dm;
            } else {
                this.want[gas] += dm;
            }
        }

        /** How much of the wanted flows this node can give. */
        void share() {
            double sum = 0.0;
            for (int id : this.wantRow.fresh()) sum += this.want[id];
            for (int id : this.wantRow.gases) {
                double want = this.want[id], have = (this.present >>> id & 1L) != 0L ? this.mass[id] : 0.0;
                this.scale[id] = want > have && want > 1.0E-12 ? have / want : 1.0;
            }
            this.nodeScale = sum > 1.0E-12 ? Math.min(1.0, 0.25 * this.copyTotal / sum) : 1.0;
        }

        void take(int gas, double dm) {
            if ((this.moved >>> gas & 1L) == 0L) {
                this.moved |= 1L << gas;
                this.deltaRow = this.deltaRow.with(gas);
                this.delta[gas] = 0.0 - dm;
            } else {
                this.delta[gas] -= dm;
            }
        }

        void give(int gas, double dm) {
            if ((this.moved >>> gas & 1L) == 0L) {
                this.moved |= 1L << gas;
                this.deltaRow = this.deltaRow.with(gas);
                this.delta[gas] = 0.0 + dm;
            } else {
                this.delta[gas] += dm;
            }
        }

        /** The transfers of this round, then temperature and pressure from what is there now. */
        void settle() {
            if (this.moved != 0L) {
                boolean other = false;
                for (int id : this.deltaRow.fresh()) {
                    boolean here = (this.present >>> id & 1L) != 0L;
                    double next = (here ? this.mass[id] : 0.0) + this.delta[id];
                    if (next <= 0.0) {
                        if (here) {
                            this.map.remove(GasSolver.this.gases.type[id]);
                            other = true;
                        }
                        continue;
                    }
                    this.mass[id] = next;
                    if (!here) {
                        this.map.put(GasSolver.this.gases.type[id], next);
                        other = true;
                    }
                }
                this.changed = true;
                if (other) this.walk();
                this.add();
            }
            this.energy = this.energy + this.deltaEnergy;
            if (this.total <= 1.0E-9 || this.capacity <= 1.0E-9) {
                if (this.present != 0L) {
                    this.map.clear();
                    this.walk();
                    this.add();
                }
                this.energy = 0.0;
                this.temperature = ROOM;
                this.pressure = 0.0;
                return;
            }
            this.previousPressure = this.pressure;
            this.temperature = atLeast(this.energy / this.capacity, COLDEST);
            this.pressure = this.pressure(this.total, this.constant, this.nodeVolume + this.volumeChange, this.temperature) / this.size;
        }
    }

    /* ---------------------------------------------------------------- one connection */

    private final class Edge {
        final DuctEdge edge;
        final Node a, b;
        final double radius, opening, length, pump;
        /** 1: the pump lets nothing through from B to A; -1: nothing from A to B */
        final int pumps;
        /** 1: only from A to B, -1: only from B to A */
        final int way;
        final SmartEdge smart;
        /** the gases that may pass */
        final long passes;
        double flow, previous;

        /** this round's transfer */
        boolean flows;
        Node from, to;
        double fromT, sign, moved;
        GasRows.Row row;
        double[] dm = new double[8];
        /** this round's heat (0: none; adding it would change nothing) */
        double heat;

        Edge(DuctEdge edge, Node a, Node b) {
            this.edge = edge;
            this.a = a;
            this.b = b;
            this.radius = edge.getRadius();
            this.opening = this.radius + (edge instanceof ApertureEdge e ? Math.max(e.getAperture(), -this.radius) : 0.0);
            this.length = edge.getLength();
            this.flow = edge.getCurrentFlowRate();
            double pump = 0.0;
            int pumps = 0;
            if (edge instanceof PumpEdge e) {
                DuctNodePos target = e.getTarget();
                if (target != null && target.equals(edge.getNodeB())) {
                    pump = e.getPumpPressure();
                    pumps = target.equals(edge.getNodeA()) ? 2 : 1;
                } else if (target != null && target.equals(edge.getNodeA())) {
                    pump = -e.getPumpPressure();
                    pumps = -1;
                }
            }
            this.pump = pump;
            this.pumps = pumps;
            this.way = edge instanceof OneWayEdge e ? e.getReversed() ? -1 : 1 : 0;
            this.smart = edge instanceof SmartEdge e && e.getFilter() != SmartEdge.FilterType.NONE ? e : null;
            long passes = GasSolver.this.gases.registered;
            if (edge instanceof FilteredEdge e) {
                HashSet<GasType> filter = e.getFilter();
                boolean without = e.getBlacklist();
                for (int id = 0; id < GasSolver.this.gases.count; id++) if (filter.contains(GasSolver.this.gases.type[id]) == without) passes &= ~(1L << id);
            }
            this.passes = passes;
        }

        /** The flow this connection wants, and the heat through it. Nothing is changed but what nodes are asked for. */
        void ask(double time) {
            Node a = this.a, b = this.b;
            this.flows = false;
            this.heat = 0.0;
            if (a == null || b == null) throw new NullPointerException("a duct connection without its node: " + this.edge.getNodeA() + " - " + this.edge.getNodeB());
            if (!a.loaded || !b.loaded) return;
            if (a.copyTotal <= 1.0E-9 && b.copyTotal <= 1.0E-9) return;
            double viscosity = (a.viscosity + b.viscosity) / 2.0;
            double flow = GasPhysics.INSTANCE.calculateFlow(a.p, b.p, this.opening, this.length, a.density, b.density, viscosity, this.pump, this.previous);
            double most = (a.p > b.p ? a : b).most(this.opening);
            if (-most > most) throw new IllegalArgumentException("Cannot coerce value to an empty range: maximum " + most + " is less than minimum " + -most + ".");
            flow = flow < -most ? -most : flow > most ? most : flow;
            if (this.way > 0 && flow < 0.0 || this.way < 0 && flow > 0.0) flow = 0.0;
            if (Double.isInfinite(flow) || Double.isNaN(flow)) flow = 0.0;
            if (this.smart != null) {
                Node up = flow > 0.0 ? a : b;
                double value = this.smart.getFilter() == SmartEdge.FilterType.PRESSURE ? up.p : up.t;
                double limit = this.smart.getComparisonValue();
                if (!(this.smart.getMoreThan() ? value >= limit : value <= limit)) return;
            }
            double dt = flow * time;
            if (!(dt == 0.0)) {
                boolean forward = dt > 0.0;
                Node from = forward ? a : b;
                if (this.pumps == 2 || (forward ? this.pumps < 0 : this.pumps > 0)) return;      // against its pump nothing passes, heat neither
                int[] order = from.row.inRegistry();
                double can = 0.0;
                for (int id : order) if ((this.passes >>> id & 1L) != 0L) can += from.mass[id];
                if (can <= 1.0E-12) return;
                double wants = atMost(Math.abs(dt), can);
                GasRows.Row row = GasSolver.this.gases.root;
                int n = 0;
                for (int id : order) {
                    if ((this.passes >>> id & 1L) == 0L) continue;
                    double m = from.mass[id];
                    if (m <= 0.0) continue;
                    double part = m / can;
                    double dm = atMost(wants * part, m);
                    if (n == this.dm.length) this.dm = java.util.Arrays.copyOf(this.dm, n * 2);
                    this.dm[n++] = 0.0 + dm;
                    row = row.with(id);
                    from.want(id, dm);
                }
                this.flows = true;
                this.from = from;
                this.to = forward ? b : a;
                this.fromT = from.t;
                this.sign = forward ? 1.0 : -1.0;
                this.row = row;
            }
            double both = a.conductivity > 1.0E-4 && b.conductivity > 1.0E-4 ? a.conductivity * b.conductivity / (a.conductivity + b.conductivity) : 0.0;
            double heat = both * (Math.PI * this.radius * this.radius) * ((a.t - b.t) / this.length) * time;
            double limit = Math.min(Math.abs(a.energy) + 1.0, Math.abs(b.energy) + 1.0);
            if (Double.isNaN(heat) || Double.isInfinite(limit) || Double.isNaN(limit) || !(a.copyTotal >= 0.1) || !(b.copyTotal >= 0.1) || !(a.copyCapacity >= 0.001)
                    || !(b.copyCapacity >= 0.001)) return;
            this.heat = Mth.m_14008_(heat, -Math.abs(b.energy), Math.abs(a.energy));
        }

        /** Kelvin's second pass over the connections: the same wishes once more. */
        void askAgain() {
            int[] gases = this.row.gases;
            for (int k = 0; k < gases.length; k++) this.from.want[gases[k]] += this.dm[k];
        }

        /** The scaled transfer; the first time the wanted masses are replaced by what is really moved. */
        void move(double time, boolean first) {
            Node from = this.from, to = this.to;
            int[] gases = this.row.gases;
            if (first) {
                for (int k = 0; k < gases.length; k++) this.dm[k] = this.dm[k] * from.scale[gases[k]] * from.nodeScale;
            }
            double sum = 0.0;
            for (int k : this.row.freshPlaces()) {
                double dm = this.dm[k];
                if (dm <= 0.0) continue;
                int id = gases[k];
                sum += dm;
                from.take(id, dm);
                to.give(id, dm);
                double heat = dm * GasSolver.this.gases.cv[id] * this.fromT;
                from.deltaEnergy -= heat;
                to.deltaEnergy += heat;
            }
            this.moved = sum / time * this.sign;
            this.flow = this.flow + this.moved;
        }

        void warm() {
            this.a.deltaEnergy -= this.heat * 0.5;
            this.b.deltaEnergy += this.heat * 0.5;
        }
    }

    /* ---------------------------------------------------------------- one round */

    private void round(double time, boolean first) {
        Node[] nodes = this.nodes;
        Edge[] edges = this.edges;
        int n = this.nodeCount, m = this.edgeCount;
        for (int i = 0; i < m; i++) {
            Edge e = edges[i];
            e.previous = e.flow;
            e.flow = 0.0;
        }
        for (int i = 0; i < n; i++) {
            Node o = nodes[i];
            if (o.loaded && !(first && o.justMade)) o.own(time);
        }
        for (int i = 0; i < n; i++) nodes[i].look();
        for (int i = 0; i < m; i++) edges[i].ask(time);
        for (int i = 0; i < m; i++) if (edges[i].flows) edges[i].askAgain();
        for (int i = 0; i < n; i++) if (nodes[i].wanted != 0L) nodes[i].share();
        for (int i = 0; i < m; i++) if (edges[i].flows) edges[i].move(time, true);
        for (int i = 0; i < m; i++) if (edges[i].flows) edges[i].move(time, false);
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < m; i++) if (edges[i].heat != 0.0) edges[i].warm();
        for (int i = 0; i < n; i++) nodes[i].settle();
    }
}
