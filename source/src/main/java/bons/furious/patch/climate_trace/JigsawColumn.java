package bons.furious.patch.climate_trace;

import bons.pure.terrain.ClimateLinks;
import bons.pure.terrain.MixinCensus;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawConfig;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawGenerator;
import dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawStructure;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

/**
 * Bons and Furious switch lithostitched_jigsaw_biome_first (Lithostitched 1.8.1 with Minecraft 1.21.1 world generation; both sides; since 1.1.4).
 *
 * <p>Why. A jigsaw structure that stands on the ground (a village, an outpost and most of the structures mods add) is tried in every chunk its placement picks. Each try rolls
 * its first piece, measures the ground under the middle of it - the terrain noise of a whole column, by far the dearest part - and then looks up the biome there. In a pack
 * with hundreds of such structures most tries end at that last question: the wrong biome.
 *
 * <p>What the switch does. Before the ground is measured it asks which biomes that column has at any height the ground can be at ({@link ColumnPlan}: usually one or a few looks).
 * When the structure allows none of them, the try ends there, empty, as it would have ended after the measurement. When it allows one, everything runs as before.
 *
 * <p>Nothing else depends on the part left out: the height comes from the generator's noise alone (only for Minecraft's generator and types that do not change its height
 * code), the first piece's height is moved after the measurement and the piece is thrown away with the try, no random number is drawn between the measurement and the biome
 * question, and each try has a random source of its own. What the biome look-up would have left behind (the entry a climate tree found last) is settled as {@link Trace.Owed}
 * describes. The question is only asked first for the structure types whose own code ends with it (JigsawStructure and Lithostitched's jigsaw structure, asked by
 * Structure.findValidGenerationPoint itself): a mod that asks for the place and tests the biome its own way gets the place. A mixin that changes how the place, its biome or
 * the ground is found has to be one that was read ({@link Code}); with any other the switch stays out.
 *
 * <p>Ported to 1.21.1: a structure can keep a distance from the world's lowest and highest block (its dimension padding), and Lithostitched ends the try between the measurement
 * and the biome question where the first piece breaks it. The try is empty either way; only then no biome is looked up, and {@link Ground} counts that as one more way it can
 * have gone. A start that snaps to a surface (Lithostitched's own kind of projection, which reads the blocks of the column) is left alone.
 *
 * <p>The first tries a run would leave out, and later one in many, run the original way and are compared; a difference is logged and switches this off.
 * -Dbons_and_furious.jigsawColumn=false turns it off; .metrics=true prints counts at JVM exit; .verify=true (rigs) compares every one and leaves nothing out.
 */
public final class JigsawColumn {
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.jigsawColumn.verify");
    static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.jigsawColumn.metrics");
    public static volatile boolean enabled = Trace.ENABLED && !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.jigsawColumn", "true"));
    /** Tries asked first / ended there / allowed at some height / not followed / looks made / compared / differences. */
    public static final LongAdder TRIES = new LongAdder(), LEFT = new LongAdder(), ALLOWED = new LongAdder(), ODD = new LongAdder(), LOOKS = new LongAdder(),
            CHECKED = new LongAdder(), WRONG = new LongAdder();
    private static final AtomicInteger COUNT = new AtomicInteger(), STRIKES = new AtomicInteger();
    private static final int FIRST = 32, EVERY = 1024;
    private static volatile boolean told;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious lithostitched_jigsaw_biome_first: tries " + TRIES.sum() + ", ended at the biome "
                    + LEFT.sum() + ", allowed at some height " + ALLOWED.sum() + ", not followed " + ODD.sum() + ", looks " + LOOKS.sum() + ", compared " + CHECKED.sum() + ", different "
                    + WRONG.sum() + "; look-ups made after all " + Trace.PAID.sum() + ", not needed " + Trace.DROPPED.sum() + ", kept " + Trace.KEPT.sum() + ", wrong " + Trace.WRONG.sum()
                    + (VERIFY ? " (verify mode, nothing left out)" : "")), "Bons and Furious jigsaw column summary"));
        }
    }

    /** Generators whose height answers are NoiseBasedChunkGenerator's own: a function of the noise, between the world's lowest and highest block. */
    private static final ClassValue<Boolean> HEIGHTS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (!NoiseBasedChunkGenerator.class.isAssignableFrom(type)) return false;
            try {
                for (Class<?> c = type; c != NoiseBasedChunkGenerator.class; c = c.getSuperclass())
                    for (java.lang.reflect.Method m : c.getDeclaredMethods())
                        if (m.getName().equals("getBaseHeight") || m.getName().equals("getFirstFreeHeight") || m.getName().equals("getFirstOccupiedHeight") || m.getName().equals("getBiomeSource")) return false;
            } catch (LinkageError | RuntimeException e) {
                // a method of the generator names a type that is not here: a ClassValue does not remember a throw, so it would come back at every try
                return !Code.stays("a generator that cannot be read, " + type.getName() + " (" + e + "),", "the ground's height");
            }
            for (Class<?> c = type; c != Object.class; c = c.getSuperclass())
                if (Code.stays(MixinCensus.unknownAt(c, Code.HEIGHT, false, Code.HEIGHTS), "the ground's height")) return false;
            return true;
        }
    };

    /** Who changes the methods this switch leaves the end of out. */
    private static final class Code {
        /** Read: each works before the generator measures the ground (the start height, the depth), or is the way to the generator. */
        private static final Set<String> PLACE = Set.of("dev.worldgen.lithostitched.mixin.common.JigsawStructureMixin",
                "com.faboslav.structurify.common.mixin.structure.jigsaw.JigsawStructureMixin");
        /** Read: gives Lithostitched's own structure the settings Structurify's players chose, before the generator sees them. */
        private static final Set<String> SETTINGS = Set.of("com.faboslav.structurify.common.mixin.compat.lithostitched.LithostitchedAlternateJigsawStructureMixin");
        /** Read: remembers heights; returns the generator's biome source field, as Minecraft's own method does; gives the generator's own random draws (spawns, surface, structure starts) an object without locks, in whatever method: a height draws nothing. */
        static final Set<String> HEIGHT = Set.of("com.faboslav.structurify.common.mixin.ChunkGeneratorMixin", "dev.worldgen.lithostitched.mixin.common.ChunkGeneratorAccessor",
                "com.ishland.c2me.opts.worldgen.general.mixin.random_instances.MixinRedirectAtomicSimpleRandom");
        /** The methods between a height and the noise: Mojang's names, which the running game has, and Yarn's. */
        static final String[] HEIGHTS = {"getBaseHeight", "getHeight", "iterateNoiseColumn", "sampleHeightmap", "getFirstFreeHeight", "getHeightOnGround", "getBiomeSource"};
        /** Said once each: several chunk threads can ask at the same moment. */
        private static final Set<String> TOLD = ConcurrentHashMap.newKeySet();
        static final boolean READ;

        static {
            String who;
            try {
                // whoever only sees a try begin or end sees the same: nothing, as without the switch
                who = MixinCensus.unknownAt(Structure.class, Set.of(), true, "findValidGenerationPoint", "getValidStructurePosition");
                if (who == null) who = MixinCensus.unknownAt(Structure.class, Set.of(), false, "isValidBiome", "isBiomeValid");
                if (who == null) who = MixinCensus.unknownAt(JigsawStructure.class, PLACE, false, "findGenerationPoint", "getStructurePosition");
                if (who == null) who = MixinCensus.unknown(AlternateJigsawStructure.class, SETTINGS);
                if (who == null) who = MixinCensus.unknown(AlternateJigsawGenerator.class, Set.of());
            } catch (LinkageError | RuntimeException e) {
                who = "something that cannot be read (" + e + ")";
            }
            READ = !stays(who, "how a structure's place is found");
        }

        static boolean stays(String who, String what) {
            if (who != null && TOLD.add(who + what)) Trace.LOGGER.info("Bons and Furious: lithostitched_jigsaw_biome_first stays out: {} changes {} and has not been checked", who, what);
            return who != null;
        }
    }

    /** Structure.findValidGenerationPoint of this thread, while it asks one of the two types for its place. */
    private static final class Try {
        Structure.GenerationContext context;
        /** This try would have been left out; it runs to be compared. */
        Ground expect;
    }

    private static final ThreadLocal<Try> TRY = ThreadLocal.withInitial(Try::new);

    private JigsawColumn() {
    }

    /** What {@link #around} runs: Structure.findGenerationPoint and the biome test behind it. */
    @FunctionalInterface
    public interface Original {
        Optional<Structure.GenerationStub> run();
    }

    /** True for the structure types whose place is only tested by Structure.findValidGenerationPoint. */
    public static boolean asks(Structure structure) {
        Class<?> c = structure.getClass();
        return enabled && (c == JigsawStructure.class || c == AlternateJigsawStructure.class);
    }

    /** Structure.findValidGenerationPoint asks such a structure for its place. */
    public static Optional<Structure.GenerationStub> around(Structure.GenerationContext context, Original original) {
        Try t = TRY.get();
        Structure.GenerationContext outer = t.context;
        Ground outerExpect = t.expect;
        t.context = context;
        t.expect = null;
        try {
            Optional<Structure.GenerationStub> place = original.run();
            if (t.expect != null) compare(t, context, place);
            return place;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        } finally {
            t.context = outer;
            t.expect = outerExpect;
        }
    }

    /**
     * Lithostitched's jigsaw generator is about to measure the ground: true when the structure allows no biome of that column, whatever the height, and the try can end here.
     */
    public static boolean nowhere(Structure.GenerationContext context, AlternateJigsawConfig config, BlockPos start, PoolElementStructurePiece piece) {
        Try t = TRY.get();
        if (t.context != context || !enabled || Places.broken || !Code.READ) return false;
        Optional<Heightmap.Types> type = config.startProjection().flatMap(either -> either.right());
        ChunkGenerator generator = context.chunkGenerator();
        if (type.isEmpty() || !HEIGHTS.get(generator.getClass())) return false;
        BiomeSource source = generator.getBiomeSource();
        RandomState state = context.randomState();
        if (!Chain.flat(state.sampler())) return false;
        Chain chain = Chain.of(source);
        if (!chain.known) return false;
        if (!told) {
            told = true;
            Trace.LOGGER.info("Bons and Furious: lithostitched_jigsaw_biome_first applies (a jigsaw structure's biome is asked before its ground is measured){}",
                    VERIFY ? " - verify mode, nothing left out" : "");
        }
        if (METRICS) TRIES.increment();
        BoundingBox box = piece.getBoundingBox();
        int x = (box.maxX() + box.minX()) / 2, z = (box.maxZ() + box.minZ()) / 2;
        LevelHeightAccessor level = context.heightAccessor();
        int low = level.getMinBuildHeight(), height = level.getHeight(), lift = 2 * start.getY() - piece.getPosition().getY();
        try {
            Climate.Sampler sampler = state.sampler();
            ColumnPlan plan = new ColumnPlan(source, sampler, x >> 2, z >> 2, lift + low >> 2, lift + low + height >> 2, context.validBiome());
            if (METRICS) LOOKS.add(plan.looks);
            if (plan.odd) {
                if (METRICS) ODD.increment();
                if (STRIKES.incrementAndGet() == 64) {
                    enabled = false;
                    Trace.LOGGER.info("Bons and Furious: lithostitched_jigsaw_biome_first is off for the rest of this run: the biome look-ups of this world cannot be followed");
                }
                return false;
            }
            if (plan.met) {
                if (METRICS) ALLOWED.increment();
                return false;
            }
            if (METRICS) LEFT.increment();
            int above = Integer.MIN_VALUE, below = Integer.MAX_VALUE;
            DimensionPadding padding = config.dimensionPadding();
            if (padding != DimensionPadding.ZERO) {              // as Lithostitched tests it: that object, not its values
                int foot = start.getY() - piece.getGroundLevelDelta();       // the first piece's lowest block, before the ground's height is added
                above = low + padding.bottom() - foot;
                below = level.getMaxBuildHeight() - padding.top() - (foot + box.maxY() - box.minY());
            }
            Ground ground = new Ground(plan, generator, source, state, x, z, lift, type.get(), LevelHeightAccessor.create(low, height), above, below);
            int i = COUNT.getAndIncrement();
            if (VERIFY || i < FIRST || i % EVERY == 0) {
                t.expect = ground;
                return false;
            }
            ground.leave();
            return true;
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** The look-up that is left out: the biome at the ground of that column. */
    private static final class Ground extends Places {
        private final ChunkGenerator generator;
        private final RandomState state;
        final int x, z, lift;
        private final Heightmap.Types type;
        private final LevelHeightAccessor level;
        /** Below or above these heights the first piece breaks the structure's dimension padding and no biome is looked up; {@link #padded}: there are such heights. */
        private final int above, below;
        private final boolean padded;
        /** The trees it asks at one height or another. */
        final Trace.Tree[] tree;
        /** By tree: every leaf it can hold after it, for all heights the ground can be at; null: any. */
        final Object[][] can;
        /** By tree: whatever the height, it goes on owing what it owes now. */
        private final boolean[] same;
        private boolean measured;
        /** The ground's height is one of those. */
        private boolean none;
        int y;

        Ground(ColumnPlan plan, ChunkGenerator generator, BiomeSource source, RandomState state, int x, int z, int lift, Heightmap.Types type, LevelHeightAccessor level,
                int above, int below) throws Throwable {
            super(source, state.sampler());
            this.generator = generator;
            this.state = state;
            this.x = x;
            this.z = z;
            this.lift = lift;
            this.type = type;
            this.level = level;
            this.above = above;
            this.below = below;
            padded = above > level.getMinBuildHeight() || below < level.getMaxBuildHeight();
            List<Trace.Tree> trees = new ArrayList<>(4);
            for (ColumnPlan.Answer a : plan.answers()) for (Trace.Tree t : a.tree) if (!trees.contains(t)) trees.add(t);
            tree = trees.toArray(new Trace.Tree[0]);
            can = new Object[tree.length][];
            same = new boolean[tree.length];
            for (int i = 0; i < tree.length; i++) {
                Trace.Owed owed = Trace.owed(tree[i]);
                Object held = note(tree[i], 0);
                List<Object> leaves = new ArrayList<>(8);
                boolean any = false, keeps = owed != null && !owed.known;
                for (ColumnPlan.Answer a : plan.answers()) {
                    int j = 0;
                    while (j < a.tree.length && a.tree[j] != tree[i]) j++;
                    Object after = j < a.tree.length ? a.leaf[j] : held;        // not asked at some heights: there it keeps what it holds
                    any |= !add(leaves, after);
                    if (j < a.tree.length) keeps &= after == owed;
                }
                if (padded) any |= !add(leaves, held);
                can[i] = any ? null : leaves.toArray();
                same[i] = keeps;
            }
        }

        /** False: it can be any leaf. */
        private static boolean add(List<Object> leaves, Object leaf) {
            if (leaf instanceof Trace.Owed o) {
                if (o.can == null) return false;
                for (Object c : o.can) add(leaves, c);
                return true;
            }
            for (Object o : leaves) if (o == leaf) return true;
            leaves.add(leaf);
            return true;
        }

        /** The look-up is left out: each tree holds the leaf it leaves at every height, or owes it. */
        void leave() {
            for (int i = 0; i < tree.length; i++) {
                if (same[i]) continue;
                if (can[i] == null || can[i].length > 1) {
                    Trace.owe(tree[i], new Trace.Owed(this, can[i], false));
                    continue;
                }
                Trace.drop(tree[i]);
                if (tree[i].bons$last().get() != can[i][0]) {
                    tree[i].bons$last().set(can[i][0]);
                    ClimateLinks.forget();
                }
            }
        }

        @Override
        int count() {
            return 1;
        }

        @Override
        int price() {
            return 64;
        }

        @Override
        long asks(int i) {
            return (1L << tree.length) - 1;
        }

        @Override
        long bit(Trace.Tree t) {
            for (int i = 0; i < tree.length; i++) if (tree[i] == t) return 1L << i;
            return 0L;
        }

        @Override
        void ready() {
            if (measured) return;
            int ground = generator.getFirstFreeHeight(x, z, type, level, state);
            y = lift + ground;
            none = ground < above || ground > below;
            measured = true;
        }

        @Override
        void look(int i) {
            if (!none) source.getNoiseBiome(x >> 2, y >> 2, z >> 2, sampler);
        }
    }

    /** The try ran to its end: the biome it found is not allowed, it lies where it was expected, and each tree holds one of the leaves it could hold. */
    private static void compare(Try t, Structure.GenerationContext context, Optional<Structure.GenerationStub> place) throws Throwable {
        if (METRICS) CHECKED.increment();
        String wrong = null;
        Ground g = t.expect;
        if (place.isPresent()) {
            BlockPos p = place.get().position();
            g.ready();
            if (p.getX() != g.x || p.getZ() != g.z || p.getY() != g.y) {
                wrong = "a place other than expected";
            } else {
                Holder<Biome> biome = g.source.getNoiseBiome(g.x >> 2, g.y >> 2, g.z >> 2, g.sampler);
                if (context.validBiome().test(biome)) wrong = "the allowed biome " + biome;
                for (int i = 0; i < g.tree.length && wrong == null; i++) {
                    Trace.Owed owed = Trace.owed(g.tree[i]);
                    if (owed != null && !owed.known) Trace.pay(g.tree[i], owed);
                    Object leaf = g.tree[i].bons$last().get();
                    boolean there = g.can[i] == null;
                    if (!there) for (Object o : g.can[i]) there |= o == leaf;
                    if (!there) wrong = "a climate tree at an entry that was not expected";
                    else if (VERIFY) Trace.owe(g.tree[i], new Trace.Owed(g, g.can[i], true));
                }
            }
        }
        if (wrong == null) return;
        WRONG.increment();
        if (WRONG.sum() <= 20) Trace.LOGGER.error("Bons and Furious: lithostitched_jigsaw_biome_first: a structure without an allowed biome in its column had {} at {} {} {}{}", wrong, g.x, g.y, g.z,
                VERIFY ? "" : "; it is off for the rest of this run, the ground is measured first");
        if (!VERIFY) enabled = false;
    }
}
