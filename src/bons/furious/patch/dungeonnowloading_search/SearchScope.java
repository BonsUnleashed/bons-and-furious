package bons.furious.patch.dungeonnowloading_search;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;

/**
 * Bons and Furious switch dungeonnowloading_search_lazy_pieces (Dungeon Now Loading 2.2 for Minecraft 1.20.1; both sides,
 * wherever a structure search runs). SRG member names.
 *
 * <p>A structure search (/locate, an explorer map, a cartographer, an eye of ender, a dolphin) asks for every candidate chunk
 * only whether the structure could start there: StructureCheck.canCreateStructure calls
 * {@code structure.findValidGenerationPoint(context).isPresent()} and throws the result away. Minecraft's jigsaw structures
 * answer with a stub that assembles its pieces only when asked. Dungeon Now Loading's structures with an extra surface pool
 * (the labyrinth) assemble their whole jigsaw, and a second one, inside findGenerationPoint (addExtraSurfacePieces calls
 * getPiecesBuilder at once), also for candidates whose biome then fails. One search for the labyrinth of the explorer map
 * that Dungeon Now Loading adds to dungeon chests took 2.4 to 4.8 s that way, on the server thread unless Async Locator
 * moved it to its own thread, and allocated gigabytes.
 *
 * <p>With the switch, inside a search's presence test (and only there) addExtraSurfacePieces returns a stub at the same
 * position that does Dungeon Now Loading's assembly when its pieces are asked for, instead of doing it first. The presence
 * test reads only the position (Structure.findValidGenerationPoint tests the biome there), so it answers the same and never
 * asks. Anything that does ask for the pieces inside the test (another mod's check) gets them from Dungeon Now Loading's own
 * method, run then, with the same context. Real generation (Structure.generate) is outside the test and runs as shipped, so
 * worlds do not change.
 *
 * <p>What the answer could depend on besides the position: the assembly itself. It reads structure templates and, for
 * terrain-matching pieces, terrain heights; it makes no biome lookup (Minecraft's JigsawPlacement has none; in a recorded
 * flight, 1,013 of 1,013 CPU samples of the searching thread were inside this assembly and none in a biome lookup), so the
 * biome test that follows sees the same per-thread lookup history. Its random source belongs to the context of this one
 * test.
 *
 * <p>-Dbons_and_furious.dnlSearch=false: as shipped for one start. .metrics=true prints a summary at exit. .verify=true
 * (verification runs): every presence test of such a structure is answered twice, with a deferred and with an immediate
 * assembly from two equal contexts, and compared (WRONG counts and logs differences; the immediate answer is used).
 */
public final class SearchScope {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.dnlSearch.verify");
    public static final boolean ACTIVE = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.dnlSearch", "true"));
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.dnlSearch.metrics");
    public static final LongAdder DEFERRED = new LongAdder(), ASSEMBLED_LATER = new LongAdder(), VERIFIED = new LongAdder(), WRONG = new LongAdder();
    /** [0] = presence tests this thread is inside, [1] = "assemble now" calls this thread is inside, [2] = deferrals of the innermost test. */
    private static final ThreadLocal<int[]> STATE = ThreadLocal.withInitial(() -> new int[3]);
    private static volatile boolean announced;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious dungeonnowloading_search_lazy_pieces: assemblies deferred "
                    + DEFERRED.sum() + ", of them asked for later " + ASSEMBLED_LATER.sum()
                    + (VERIFY ? ", presence tests compared " + VERIFIED.sum() + ", differing " + WRONG.sum() : "")), "Bons and Furious labyrinth search summary"));
        }
    }

    private SearchScope() {
    }

    /** StructureCheck.canCreateStructure, around structure.findValidGenerationPoint(context): returns what exit needs. */
    public static int enter() {
        int[] s = STATE.get();
        s[0]++;
        int deferrals = s[2];
        s[2] = 0;
        return deferrals;
    }

    /** The end of the presence test; true when an assembly was deferred inside it. */
    public static boolean exit(int outerDeferrals) {
        int[] s = STATE.get();
        s[0]--;
        boolean deferred = s[2] != 0;
        s[2] = outerDeferrals;
        return deferred;
    }

    /** True inside a search's presence test, unless the deferred assembly itself is running. */
    public static boolean deferring() {
        int[] s = STATE.get();
        return s[0] > 0 && s[1] == 0;
    }

    /** Verify mode: the second, immediate answer is computed with deferring off. */
    public static void immediate(boolean on) {
        STATE.get()[1] += on ? 1 : -1;
    }

    /**
     * The stub addExtraSurfacePieces returns inside a presence test: the same position; asked for its pieces, it runs Dungeon
     * Now Loading's method (assembleNow, with deferring off) and hands over the pieces that method built.
     */
    public static Structure.GenerationStub defer(Structure.GenerationStub stub, Supplier<Structure.GenerationStub> assembleNow) {
        STATE.get()[2]++;
        if (METRICS) DEFERRED.increment();
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: dungeonnowloading_search_lazy_pieces applies (a structure search no longer assembles Dungeon Now Loading's jigsaws for every candidate){}",
                    VERIFY ? " - verify mode, every presence test answered both ways" : "");
        }
        return new Structure.GenerationStub(stub.f_226669_(), builder -> {
            if (METRICS) ASSEMBLED_LATER.increment();
            Structure.GenerationStub built;
            int[] s = STATE.get();
            s[1]++;
            try {
                built = assembleNow.get();
            } finally {
                s[1]--;
            }
            built.m_226677_().m_192780_().f_192741_().forEach(builder::m_142679_);
        });
    }

    /** Verify mode: the deferred answer against the immediate one for one candidate. */
    public static void compare(boolean deferred, boolean immediate, Object structure, Object chunk) {
        VERIFIED.increment();
        if (deferred != immediate) {
            WRONG.increment();
            LOGGER.error("Bons and Furious: dungeonnowloading_search_lazy_pieces verify: {} at chunk {}: present {} with the deferred assembly, {} as shipped",
                    structure, chunk, deferred, immediate);
        }
    }
}
