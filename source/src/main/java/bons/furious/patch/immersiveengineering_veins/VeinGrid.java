package bons.furious.patch.immersiveengineering_veins;

import blusunrize.immersiveengineering.api.excavator.MineralVein;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Bons and Furious switch immersiveengineering_vein_overlap_grid (Immersive Engineering 12.4.2-194 for Minecraft 1.21.1; both
 * sides, wherever chunks are generated; ported from the Forge switch for 10.2.0-183 for Minecraft 1.20.1: Mojang member names,
 * the logic is unchanged).
 *
 * <p>Immersive Engineering's mineral vein feature (FeatureMineralVein -> ExcavatorHandler.generatePotentialVein) runs in the
 * feature step of every new chunk. Where its noise passes the threshold it draws a radius and then asks whether the new
 * vein would cross an existing one: {@code MINERAL_VEIN_LIST.get(dimension).stream().anyMatch(vein -> ...)} over EVERY vein
 * of the dimension, inside one lock for all dimensions. The list only grows (a vein stays listed for ever), so each test
 * costs more the larger the world gets: on a world with 410,000 veins in one dimension the tests were about a sixth of the
 * time the generation workers spent in the feature step.
 *
 * <p>With the switch the test asks a grid instead. Per dimension the veins are filed under 64-block cells; the test applies
 * Immersive Engineering's OWN predicate object (the one it passes to anyMatch) to the veins filed in the cells that the new
 * chunk, grown by the reach below, touches, plus the few veins the grid does not file. It answers what anyMatch answers:
 * <ul>
 * <li>The predicate is true for a vein only when the squared distance between the two columns is below the square of the
 *     vein's radius or below the square of the new radius, which is 12 + nextInt(32), at most 43 (generatePotentialVein and
 *     its lambda are fingerprinted). With coordinates within +-2^26 blocks and a radius in [0, 4096] nothing in that
 *     arithmetic overflows, so such a vein lies less than max(its radius, 43) blocks from the new column on both axes. The
 *     new column lies in the chunk. The reach is the largest filed radius, at least 43, so every vein that can pass the
 *     predicate is in a cell the grown chunk touches.</li>
 * <li>Veins outside that normal form (a radius below 0 or above 4096, a column beyond +-2^26) are kept in a separate list
 *     and tested every time. A chunk beyond +-2^26 is not answered at all (the original scan runs).</li>
 * <li>The predicate has no side effect and anyMatch's answer does not depend on the order, so testing fewer veins in
 *     another order gives the same boolean. The random draw before the test is untouched, and so is everything after it.</li>
 * </ul>
 *
 * <p>Keeping the grid equal to the list. All of this runs inside Immersive Engineering's own lock (the test and addVein hold
 * it). A vein added through addVein is filed as it is added. Immersive Engineering's rule for every other change is "call
 * resetCache afterwards" (its save data does when a world loads); the grid counts resetCache calls and is rebuilt from the
 * list at the next test whenever a call was not addVein's own, and also whenever the list's length or its last vein is not
 * what the grid holds. A vein's column and radius are final fields.
 *
 * <p>-Dbons_and_furious.ieVeinGrid=false keeps the original scan for one start. .metrics=true prints a summary at exit.
 * .verify=true (verification runs) also runs the original scan every time and compares the two answers (WRONG counts and
 * logs differences; the original answer is used).
 *
 * <p>The measurements above were taken on Forge 1.20.1; on 1.21.1 they are not measured.
 *
 * <p>Ported to 1.21.1: Immersive Engineering 12.4.2-194 for Minecraft 1.21.1 runs the same vein test (generatePotentialVein
 * gained a WorldGenLevel parameter for its biome lookups; the anyMatch call, the predicate lambda, addVein, resetCache, the
 * vein list and MineralVein are the same; the save data still clears, refills and resets the list under its lock on load).
 * Mojang member names; nothing else changed.
 */
public final class VeinGrid {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.ieVeinGrid.verify");
    public static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.ieVeinGrid", "true"));
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.ieVeinGrid.metrics");
    /** 64-block cells. */
    static final int SHIFT = 6;
    /** The largest radius generatePotentialVein draws: 12 + nextInt(32). */
    static final int NEW_VEIN_REACH = 43;
    /** Veins with a larger or a negative radius are tested every time instead of being filed. */
    static final int MAX_FILED_RADIUS = 4096;
    /** Far outside any world border: differences of two such coordinates cannot overflow an int. */
    static final int MAX_COORDINATE = 1 << 26;
    public static final LongAdder TESTS = new LongAdder(), VEINS_TESTED = new LongAdder(), VEINS_LISTED = new LongAdder(), REBUILDS = new LongAdder(),
            NOT_ANSWERED = new LongAdder(), VERIFIED = new LongAdder(), WRONG = new LongAdder();
    private static final AtomicLong RESETS = new AtomicLong();
    /** Guarded by Immersive Engineering's lock on its vein list (every caller holds it). */
    private static final Map<ResourceKey<Level>, Index> INDEXES = new HashMap<>();
    private static volatile boolean announced;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious immersiveengineering_vein_overlap_grid: tests "
                    + TESTS.sum() + ", veins tested " + VEINS_TESTED.sum() + ", veins listed at those tests " + VEINS_LISTED.sum() + ", grid rebuilds "
                    + REBUILDS.sum() + ", not answered " + NOT_ANSWERED.sum()
                    + (VERIFY ? ", compared " + VERIFIED.sum() + ", differing " + WRONG.sum() : "")), "Bons and Furious vein grid summary"));
        }
    }

    private VeinGrid() {
    }

    /** One dimension's veins by cell. A cell holds one MineralVein or a MineralVein[] filled from the front. */
    static final class Index {
        final Long2ObjectOpenHashMap<Object> cells = new Long2ObjectOpenHashMap<>();
        final ArrayList<MineralVein> unfiled = new ArrayList<>(0);
        int count;
        MineralVein last;
        int reach = NEW_VEIN_REACH;
        long resets;

        void file(MineralVein vein) {
            ColumnPos pos = vein.getPos();
            int radius = vein.getRadius();
            if (pos == null || radius < 0 || radius > MAX_FILED_RADIUS || Math.abs((long) pos.x()) > MAX_COORDINATE
                    || Math.abs((long) pos.z()) > MAX_COORDINATE) {
                this.unfiled.add(vein);
                return;
            }
            if (radius > this.reach) this.reach = radius;
            long key = cell(pos.x() >> SHIFT, pos.z() >> SHIFT);
            Object held = this.cells.get(key);
            if (held == null) {
                this.cells.put(key, vein);
            } else if (held instanceof MineralVein first) {
                this.cells.put(key, new MineralVein[]{first, vein, null, null});
            } else {
                MineralVein[] veins = (MineralVein[]) held;
                int n = 0;
                while (n < veins.length && veins[n] != null) n++;
                if (n == veins.length) {
                    veins = Arrays.copyOf(veins, n * 2);
                    this.cells.put(key, veins);
                }
                veins[n] = vein;
            }
        }
    }

    static long cell(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    /** ExcavatorHandler.resetCache, at its head (not under the lock): one more reset. */
    public static void reset() {
        RESETS.incrementAndGet();
    }

    /**
     * ExcavatorHandler.addVein, under the lock, between its put and its resetCache call: the vein is the last of its
     * dimension's list now. A grid that was in step takes the vein and expects the reset that follows.
     */
    public static void added(ResourceKey<Level> dimension, Object vein) {
        Index index = INDEXES.get(dimension);
        if (index == null || index.resets != RESETS.get() || !(vein instanceof MineralVein v)) return;   // not built, or out of step: the next test rebuilds
        index.file(v);
        index.count++;
        index.last = v;
        index.resets++;
    }

    private static Index sync(ResourceKey<Level> dimension, List<MineralVein> list) {
        int n = list.size();
        long resets = RESETS.get();
        Index index = INDEXES.get(dimension);
        if (index != null && index.resets == resets && index.count == n && (n == 0 || list.get(n - 1) == index.last)) return index;
        INDEXES.values().removeIf(i -> i.resets != resets);          // grids of an earlier state (another world's veins) go at once
        index = new Index();
        for (int i = 0; i < n; i++) index.file(list.get(i));
        index.count = n;
        index.last = n == 0 ? null : list.get(n - 1);
        index.resets = resets;
        INDEXES.put(dimension, index);
        REBUILDS.increment();
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: immersiveengineering_vein_overlap_grid applies (the test for a crossing mineral vein asks a grid of the {} veins of {} "
                    + "instead of scanning them){}", n, dimension.location(), VERIFY ? " - verify mode, the scan runs too" : "");
        }
        return index;
    }

    /**
     * The answer of {@code veins.stream().anyMatch(predicate)} for a new vein somewhere in the chunk whose lowest block
     * coordinates are minX / minZ: 1 = true, 0 = false, -1 = not answered (the caller runs the original). The caller holds
     * Immersive Engineering's lock on its vein list.
     */
    public static int test(ResourceKey<Level> dimension, Collection<MineralVein> veins, int minX, int minZ, Predicate<Object> predicate) {
        if (!ACTIVE || !(veins instanceof List<MineralVein> list) || Math.abs((long) minX) > MAX_COORDINATE || Math.abs((long) minZ) > MAX_COORDINATE) {
            if (METRICS) NOT_ANSWERED.increment();
            return -1;
        }
        Index index = sync(dimension, list);
        int reach = index.reach;
        int x0 = (minX - reach) >> SHIFT, x1 = (minX + 15 + reach) >> SHIFT, z0 = (minZ - reach) >> SHIFT, z1 = (minZ + 15 + reach) >> SHIFT;
        int tested = 0, answer = 0;
        search:
        {
            for (int cx = x0; cx <= x1; cx++) {
                for (int cz = z0; cz <= z1; cz++) {
                    Object held = index.cells.get(cell(cx, cz));
                    if (held == null) continue;
                    if (held instanceof MineralVein vein) {
                        tested++;
                        if (predicate.test(vein)) {
                            answer = 1;
                            break search;
                        }
                    } else {
                        for (MineralVein vein : (MineralVein[]) held) {
                            if (vein == null) break;
                            tested++;
                            if (predicate.test(vein)) {
                                answer = 1;
                                break search;
                            }
                        }
                    }
                }
            }
            for (int i = 0, n = index.unfiled.size(); i < n; i++) {
                tested++;
                if (predicate.test(index.unfiled.get(i))) {
                    answer = 1;
                    break search;
                }
            }
        }
        if (METRICS) {
            TESTS.increment();
            VEINS_TESTED.add(tested);
            VEINS_LISTED.add(index.count);
        }
        return answer;
    }

    /** Verify mode: the grid's answer against the original scan's. */
    public static void compare(int grid, boolean scan, ResourceKey<Level> dimension, int minX, int minZ) {
        VERIFIED.increment();
        if ((grid == 1) != scan) {
            WRONG.increment();
            LOGGER.error("Bons and Furious: immersiveengineering_vein_overlap_grid verify: the grid answers {} and the scan {} for the chunk at block {} {} in {}",
                    grid == 1, scan, minX, minZ, dimension.location());
        }
    }
}
