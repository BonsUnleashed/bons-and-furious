package bons.furious.patch.kelvin_gas_network;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import kotlin.Pair;
import org.valkyrienskies.kelvin.api.DuctEdge;
import org.valkyrienskies.kelvin.api.DuctNetwork;
import org.valkyrienskies.kelvin.api.DuctNodePos;
import org.valkyrienskies.kelvin.api.GasType;
import org.valkyrienskies.kelvin.api.KelvinSolver;
import org.valkyrienskies.kelvin.impl.DuctNetworkServer;
import org.valkyrienskies.kelvin.impl.DuctNodeInfo;

/**
 * Verification of kelvin_gas_solver (-Dbons_and_furious.kelvinGasSolver.verify=true; verification runs only): before every
 * step Kelvin's own method and GasSolver each work on a copy of the network, and every number they leave behind is compared
 * bit by bit, with the order of the gases in every node. The network of the game is then stepped by Kelvin's own method.
 */
public final class GasCheck {
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong(), LEFT = new AtomicLong(), NODES = new AtomicLong(), EDGES = new AtomicLong();

    private GasCheck() {
    }

    /** kelvin: Kelvin's own method. */
    public static void compare(KelvinSolver kelvin, GasSolver mine, DuctNetwork<?> network, int rounds) {
        if (network.getNodeInfo().isEmpty() && network.getNodes().isEmpty()) return;
        Map<DuctEdge, Double> before = flows(network);
        DuctNetworkServer a = copy(network), b = copy(network);
        String one = null, two = null;
        try {
            kelvin.step(a, rounds);
        } catch (RuntimeException e) {
            one = e.getClass().getName();
        }
        Map<DuctEdge, Double> flowsA = flows(a);
        before.forEach(DuctEdge::setCurrentFlowRate);
        boolean did = true;
        try {
            did = mine.step(b, rounds);
        } catch (RuntimeException e) {
            two = e.getClass().getName();
        }
        Map<DuctEdge, Double> flowsB = flows(b);
        before.forEach(DuctEdge::setCurrentFlowRate);
        if (!did) {
            LEFT.incrementAndGet();
            return;
        }
        String difference = !java.util.Objects.equals(one, two) ? "stopped with " + one + " / " + two : difference(a, b, flowsA, flowsB);
        NODES.addAndGet(a.getNodeInfo().size());
        EDGES.addAndGet(flowsA.size());
        long n = VERIFIED.incrementAndGet();
        if (difference != null && DIFFERENT.incrementAndGet() <= 20) GasSolver.LOGGER.warn("Bons and Furious: {} verify: {}", GasSolver.KEY, difference);
        if (n == 100 || n >= 1000 && powerOfTen(n)) GasSolver.LOGGER.info("Bons and Furious: {} verify: {} steps checked, {} different ({} nodes, {} connections; {} steps left to Kelvin)", GasSolver.KEY, n,
                DIFFERENT.get(), NODES.get(), EDGES.get(), LEFT.get());
    }

    private static Map<DuctEdge, Double> flows(DuctNetwork<?> network) {
        Map<DuctEdge, Double> r = new java.util.IdentityHashMap<>();
        for (DuctEdge e : network.getEdges().values()) r.put(e, e.getCurrentFlowRate());
        return r;
    }

    static DuctNetworkServer copy(DuctNetwork<?> network) {
        HashMap<DuctNodePos, DuctNodeInfo> infos = new HashMap<>();
        for (Map.Entry<DuctNodePos, DuctNodeInfo> e : network.getNodeInfo().entrySet()) {
            DuctNodeInfo i = e.getValue();
            infos.put(e.getKey(), new DuctNodeInfo(i.getNodeType(), i.getCurrentTemperature(), i.getCurrentPressure(), new HashMap<>(i.getCurrentGasMasses()), i.getTotalVolume(),
                    i.getPreviousTemperatureLevel(), i.getPreviousPressure(), i.getVolumeChange(), i.getCurrentEnergy(), i.getPreviousVolumeChange(), i.getWallTemperature()));
        }
        DuctNetworkServer r = new DuctNetworkServer(false, network.getNodes(), network.getEdges(), infos, network.getUnloadedNodes(), network.getNodesInDimension(), network.getNodesByChunk());
        r.setTestingEnvironment(network instanceof DuctNetworkServer s && s.isTestingEnvironment());
        return r;
    }

    /** null: the same to the last bit. */
    static String difference(DuctNetwork<?> a, DuctNetwork<?> b, Map<DuctEdge, Double> flowsA, Map<DuctEdge, Double> flowsB) {
        if (a.getNodeInfo().size() != b.getNodeInfo().size()) return "other nodes: " + a.getNodeInfo().size() + " / " + b.getNodeInfo().size();
        Iterator<Map.Entry<DuctNodePos, DuctNodeInfo>> other = b.getNodeInfo().entrySet().iterator();
        for (Map.Entry<DuctNodePos, DuctNodeInfo> e : a.getNodeInfo().entrySet()) {
            Map.Entry<DuctNodePos, DuctNodeInfo> f = other.next();
            if (!e.getKey().equals(f.getKey())) return "other order of nodes at " + e.getKey();
            String d = difference(e.getValue(), f.getValue());
            if (d != null) return "node " + e.getKey() + ": " + d;
        }
        for (Map.Entry<Pair<DuctNodePos, DuctNodePos>, DuctEdge> e : a.getEdges().entrySet()) {
            double x = flowsA.get(e.getValue()), y = flowsB.get(e.getValue());
            if (!same(x, y)) return "flow of " + e.getKey() + ": " + x + " / " + y;
        }
        return null;
    }

    static String difference(DuctNodeInfo a, DuctNodeInfo b) {
        if (a.getNodeType() != b.getNodeType()) return "type";
        double[] x = numbers(a), y = numbers(b);
        for (int i = 0; i < x.length; i++) if (!same(x[i], y[i])) return NAMES[i] + " " + x[i] + " / " + y[i];
        if (a.getCurrentGasMasses().size() != b.getCurrentGasMasses().size()) return "other gases: " + a.getCurrentGasMasses().keySet() + " / " + b.getCurrentGasMasses().keySet();
        Iterator<Map.Entry<GasType, Double>> other = b.getCurrentGasMasses().entrySet().iterator();
        for (Map.Entry<GasType, Double> e : a.getCurrentGasMasses().entrySet()) {
            Map.Entry<GasType, Double> f = other.next();
            if (e.getKey() != f.getKey() && !e.getKey().equals(f.getKey())) return "other order of gases";
            if (!same(e.getValue(), f.getValue())) return e.getKey().getName() + " " + e.getValue() + " / " + f.getValue();
        }
        return null;
    }

    private static final String[] NAMES = {"temperature", "pressure", "energy", "wall temperature", "volume", "previous pressure", "volume change", "previous volume change"};

    private static double[] numbers(DuctNodeInfo i) {
        return new double[] {i.getCurrentTemperature(), i.getCurrentPressure(), i.getCurrentEnergy(), i.getWallTemperature(), i.getTotalVolume(), i.getPreviousPressure(), i.getVolumeChange(),
                i.getPreviousVolumeChange()};
    }

    private static boolean same(double x, double y) {
        return Double.doubleToLongBits(x) == Double.doubleToLongBits(y);
    }

    private static boolean powerOfTen(long n) {
        while (n >= 10 && n % 10 == 0) n /= 10;
        return n == 1;
    }
}
