package bons.furious.patch.alexscaves_collide;

import com.github.alexmodguy.alexscaves.server.entity.util.MagnetUtil;
import com.google.common.collect.ImmutableList;
import com.mojang.logging.LogUtils;
import java.util.AbstractList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

/**
 * Bons and Furious switch alexscaves_collide_on_demand (Alex's Caves 2.0.2, LGPL-3.0; both sides). SRG member names:
 * m_183134_ EntityGetter.getEntityCollisions, m_82369_ AABB.expandTowards, m_20272_ Entity.collide, m_198894_
 * Entity.collideBoundingBox, m_141937_ LevelHeightAccessor.getMinBuildHeight, m_20096_ Entity.onGround.
 *
 * <p>Alex's Caves replaces Entity.collide with its own copy (EntityMixin.ac_collide, HEAD, always cancels) to add the shapes of
 * its moving blocks. The copy first collects the collision shapes of the entities around the mover, then searches the
 * mover's box for moving blocks, joins both lists, and only then asks collideBoundingBox where the movement ends. Radium's
 * collideBoundingBox tests the blocks first and looks at the given list only when the blocks left some movement over: a mob
 * or item that stands on the ground (its movement is gravity, the floor takes it all) never needs the list. Without Alex's
 * Caves, Radium does not even make that entity lookup for it; with Alex's Caves both searches ran for every moving entity in
 * every tick.
 *
 * <p>This list makes the lookups when it is first read, with the arguments the handler would have used, and keeps the
 * answer for the handler's further collideBoundingBox calls (the step-up attempts). Between the handler's start and that
 * first read the game only tests block shapes, on the same thread, so the lookup sees the entities it would have seen. The
 * content, its order and everything other mods add to Level.getEntities (Valkyrien Skies' ship boxes, Aquamirae's and
 * Ad Astra's body parts, Forge's part entities) are the original's, because the lookup is the original's. Without Radium,
 * vanilla's collideBoundingBox reads the list at once and the lookup happens as before.
 *
 * <p>Only a mover that is on the ground and has no sideways movement (or no movement at all) gets this list ({@link #resting}). The
 * others need the answer nearly always. While no moving block exists they get the entity lookup at once, without the second search
 * ({@link #of}); from then on the handler makes both searches for them itself, as shipped ({@link #leaveOut}).
 *
 * <p>The search for moving blocks (AbstractMovingBlockEntity: moving metal, crushed blocks, falling tree parts) is left out as
 * long as this game has not created a single one ({@link #movingBlocks}, set by the entity's constructor): an entity that
 * does not exist cannot be found. From the first one on, the search is made as shipped, together with the entity lookup.
 *
 * <p>-Dbons_and_furious.acCollide=false keeps the handler as shipped (the config switch acts at class transformation);
 * .metrics=true counts the movements handled here and their lookups and prints them at JVM exit; .verify=true (rigs) computes every movement both
 * ways, compares the results bit for bit, counts differences and leaves the game with the original's lookups.
 */
public final class OnDemandShapes extends AbstractList<VoxelShape> {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String KEY = "alexscaves_collide_on_demand";
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.acCollide.verify");
    public static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.acCollide.metrics");
    public static final LongAdder MOVEMENTS = new LongAdder(), LOOKUPS = new LongAdder(), MOVING_SEARCHES = new LongAdder(),
            CHECKED = new LongAdder(), DIFFERENT = new LongAdder();

    /** True once an AbstractMovingBlockEntity has been created in this game (MovingBlockSeenMixin, at its constructor's end). */
    public static volatile boolean movingBlocks;

    /** UNKNOWN until the first movement has shown that both of the mixin's hooks are in the handler (see {@link #probe}). */
    public static final int UNKNOWN = 0, ON = 1, OFF = 2;
    public static volatile int state = "false".equalsIgnoreCase(System.getProperty("bons_and_furious.acCollide", "true")) ? OFF : UNKNOWN;
    private static volatile Thread prober;
    private static volatile boolean secondHook;

    /** Verify mode, per thread: 0 = the game's own call, 1 = the original handler, 2 = the on-demand handler. */
    private static final ThreadLocal<int[]> CHECK = ThreadLocal.withInitial(() -> new int[1]);

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": movements handled " + MOVEMENTS.sum()
                    + ", movements that needed the entity lookup " + LOOKUPS.sum() + ", moving block searches made " + MOVING_SEARCHES.sum()
                    + (VERIFY ? ", movements computed both ways " + CHECKED.sum() + ", different results " + DIFFERENT.sum() : "")),
                    "Bons and Furious Alex's Caves collision summary"));
        }
    }

    private final Entity entity;
    private final Level level;
    private final AABB box;
    private final Vec3 movement;
    private List<VoxelShape> shapes;

    private OnDemandShapes(Entity entity, Level level, AABB box, Vec3 movement) {
        this.entity = entity;
        this.level = level;
        this.box = box;
        this.movement = movement;
    }

    /** The mover's collision shapes for the handler; called where the handler would otherwise use an empty list. */
    public static List<VoxelShape> of(Entity entity, Level level, AABB box, Vec3 movement) {
        if (METRICS) MOVEMENTS.increment();
        if (resting(entity, movement)) return new OnDemandShapes(entity, level, box, movement);
        return lookUp(entity, level, box, movement);
    }

    /** Gravity on the ground, or no movement at all: the floor nearly always takes it all and nobody reads the list. */
    private static boolean resting(Entity entity, Vec3 movement) {
        return movement.f_82479_ == 0.0 && movement.f_82481_ == 0.0 && (entity.m_20096_() || movement.f_82480_ == 0.0);
    }

    /** Whether the handler's own lookups are left out for this movement: only where {@link #of} has less to do than they have. */
    public static boolean leaveOut(Entity entity, Vec3 movement) {
        return !movingBlocks || resting(entity, movement);
    }

    private List<VoxelShape> shapes() {
        List<VoxelShape> s = this.shapes;
        if (s == null) this.shapes = s = lookUp(this.entity, this.level, this.box, this.movement);
        return s;
    }

    private static List<VoxelShape> lookUp(Entity entity, Level level, AABB box, Vec3 movement) {
        boolean searchMovingBlocks = movingBlocks;
        if (METRICS) {
            LOOKUPS.increment();
            if (searchMovingBlocks) MOVING_SEARCHES.increment();
        }
        return lookUp(entity, level, box, movement, searchMovingBlocks);
    }

    /** The handler's own list: the entities' shapes, then the moving blocks' shapes (when any can exist). */
    static List<VoxelShape> lookUp(Entity entity, Level level, AABB box, Vec3 movement, boolean searchMovingBlocks) {
        List<VoxelShape> entities = level.m_183134_(entity, box.m_82369_(movement));
        if (!searchMovingBlocks) return entities;
        List<VoxelShape> moving = MagnetUtil.getMovingBlockCollisions(entity, box);
        return moving.isEmpty() ? entities : ImmutableList.<VoxelShape>builder().addAll(entities).addAll(moving).build();
    }

    @Override
    public VoxelShape get(int index) {
        return shapes().get(index);
    }

    @Override
    public int size() {
        return shapes().size();
    }

    @Override
    public boolean isEmpty() {
        return shapes().isEmpty();
    }

    @Override
    public Iterator<VoxelShape> iterator() {
        return shapes().iterator();
    }

    // ------------------------------------------------------------------------------------------ the two hooks

    /** Entity.collide of the entity being moved. */
    public interface Collide {
        Vec3 collide(Vec3 movement);
    }

    /** The usual state: both hooks proved present, no rig mode. */
    public static boolean on() {
        return state == ON && !VERIFY;
    }

    /**
     * The first hook's other states. True: the handler shall leave its own lookups out (its height test is made to fail, so it
     * takes the branch with the empty list, where {@link #of} hands it this list).
     */
    public static boolean firstHookSlow(Entity entity, Vec3 movement, Collide collide) {
        int s = state;
        if (s == UNKNOWN) s = probe(collide);
        if (s == ON) {
            if (!VERIFY) return leaveOut(entity, movement);
            int mode = CHECK.get()[0];
            return mode == 0 || mode == 2 && leaveOut(entity, movement);
        }
        return s == UNKNOWN && prober == Thread.currentThread();
    }

    /** The second hook's other states: true when it shall hand out the on-demand list. */
    public static boolean secondHookSlow() {
        int s = state;
        if (s == ON) return !VERIFY || CHECK.get()[0] != 1;
        if (s == UNKNOWN && prober == Thread.currentThread()) secondHook = true;
        return false;
    }

    /**
     * Once per game, at the first movement: the handler runs with a zero movement (it then moves nothing and reads no list) while the
     * first hook is on, and the second hook reports itself. Only when it did are the lookups ever left out, so a changed handler
     * can never end up with the lookups missing and nothing in their place. Other threads keep the original meanwhile.
     */
    private static int probe(Collide collide) {
        if (prober != null) return UNKNOWN;
        synchronized (OnDemandShapes.class) {
            if (state != UNKNOWN || prober != null) return state;
            prober = Thread.currentThread();
        }
        int result = OFF;
        try {
            collide.collide(Vec3.f_82478_);
            if (secondHook) result = ON;
        } finally {
            state = result;
            prober = null;
        }
        if (result == ON) LOGGER.info("Bons and Furious: {} applies (Alex's Caves' entity collision looks other entities up only when the blocks "
                + "leave some movement over){}", KEY, VERIFY ? " - verify mode, every movement is computed both ways" : "");
        else LOGGER.warn("Bons and Furious: {} is not used: Alex's Caves' collision code is not as expected; it runs as shipped", KEY);
        return result;
    }

    /** Verify mode: this movement with the original handler and with the on-demand list, compared bit for bit. */
    public static List<VoxelShape> checked(Entity entity, Level level, AABB box, Vec3 movement, Collide collide) {
        int[] mode = CHECK.get();
        if (mode[0] == 2) return of(entity, level, box, movement);
        Vec3 original, ours;
        try {
            mode[0] = 1;
            original = collide.collide(movement);
            mode[0] = 2;
            ours = collide.collide(movement);
        } finally {
            mode[0] = 0;
        }
        CHECKED.increment();
        if (!same(original, ours)) {
            DIFFERENT.increment();
            if (DIFFERENT.sum() <= 20) LOGGER.warn("Bons and Furious: {} verify: {} moving {}: original {}, on demand {}", KEY, entity, movement, original, ours);
        }
        return lookUp(entity, level, box, movement, true);
    }

    public static boolean same(Vec3 a, Vec3 b) {
        return Double.doubleToRawLongBits(a.f_82479_) == Double.doubleToRawLongBits(b.f_82479_)
                && Double.doubleToRawLongBits(a.f_82480_) == Double.doubleToRawLongBits(b.f_82480_)
                && Double.doubleToRawLongBits(a.f_82481_) == Double.doubleToRawLongBits(b.f_82481_);
    }
}