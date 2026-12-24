package bons.furious.patch.forge_listener_guard;

import bons.pure.config.PureConfig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.IEventListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch forge_event_direct_calls (Forge 1.20.1-47.4.28 with eventbus 6.2.33; both sides; since 1.1.4).
 * Idea: ours.
 *
 * What Forge does. EventBus.post walks the event's listener array; for each listener it makes one interface call to the
 * handler and that one a second interface call to a generated wrapper, which then calls the listener. In a large pack
 * every such call has another target, so the processor has to fetch the next piece of machine code from far away each
 * time. The HUD alone posts two events per HUD element and frame, each to dozens of listeners that mostly ask "is this my
 * element?" and return.
 *
 * What the switch does. At the post sites listed below the listener array is written out once as code, one direct call
 * after the other ({@link DirectCalls}), and that code runs instead of the loop: the same listeners, in the same order,
 * with the same event, the same tests of the handler, the same exception handling and the same result. The code belongs to
 * one array object. eventbus makes a new array whenever a listener is added or removed and never changes one in place, so
 * another array at the site means: the stock loop again until that array has been posted often enough to be worth new
 * code ({@link #FIRST} posts, twice as many after every rebuild at that site).
 *
 * The sites 0-11 are those of forge_listener_prologue_guard: with that switch on, the listeners it has proven to return
 * at once stay out here as well (their bit is tested in the code). All other sites are this switch's own; where another
 * mod wraps or replaces the post call there ({@link DirectSites}), the original is always called.
 *
 * Nothing is kept alive: the array is held weakly, and the code of an array that is gone is dropped ({@link #purge}).
 *
 * -Dbons_and_furious.eventDirectCalls=false switches it off at run time. -Dbons_and_furious.eventDirectCalls.verify=true
 * (verification runs only): before every direct run the plan is worked out again from the posted array and compared with
 * the one the code was written from (VERIFIED, DIFFERENT; one INFO line per power of ten).
 */
public final class DirectPost {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "forge_event_direct_calls";
    public static final int HUD_ELEMENT_PRE = 12, HUD_ELEMENT_POST = 13, HUD_PRE = 14, HUD_POST = 15, HUD_TEXT = 16, CAMERA_ANGLES = 17, FOG = 18,
            FOG_COLOR = 19, FIELD_OF_VIEW = 20, FIELD_OF_VIEW_MODIFIER = 21, MOVEMENT_INPUT = 22, FIRST_PERSON_HAND = 23, LIVING_ATTACK = 24,
            LIVING_BREATHE = 25, LIVING_TARGET = 26, LIVING_JUMP = 27, GAME_EVENT = 28, DESPAWN = 29, CAPABILITIES = 30, START_TRACKING = 31;
    static final int COUNT = 32;
    /** posts of one array before its code is written; doubled with every rebuild at the site, up to MOST */
    static final int FIRST = 256, MOST = 1 << 20;
    /** FIRST; a harness may ask for code sooner */
    private static int first = FIRST;
    /** arrays shorter than this stay on the stock loop */
    static final int FEWEST = 4;
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.eventDirectCalls.verify");
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong();
    static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.eventDirectCalls", "true")) && PureConfig.isEnabled(KEY);

    private static volatile IEventBus bus;
    private static volatile boolean initDone;
    private static BusInternals BI;
    private static final State[] STATES = new State[COUNT];
    private static final int[] BUILDS = new int[COUNT];
    private static final Object LOCK = new Object();
    private static volatile boolean announced;
    private static int beat;

    /** One site's current array and its code. */
    private static final class State {
        final WeakReference<IEventListener[]> array;
        final GuardTable table;
        final int need;
        /** counted without a lock: it only decides when the code is written */
        int posts;
        volatile DirectCalls code;

        State(IEventListener[] listeners, GuardTable table, int need) {
            this.array = new WeakReference<>(listeners);
            this.table = table;
            this.need = need;
        }
    }

    private DirectPost() {}

    /** The wrapped MinecraftForge.EVENT_BUS.post(event) of one of this switch's own sites. */
    public static boolean post(int site, IEventBus b, Event event, Operation<Boolean> original) {
        if (!enabled || DirectSites.FOREIGN[site] || b != bus && !ready(b)) return original.call(b, event);
        BusInternals bi = BI;
        if ((boolean) BusInternals.SHUTDOWN.getVolatile((EventBus) b)) return false;
        if (bi.checkTypes && !bi.baseType.isInstance(event)) return original.call(b, event);
        IEventListener[] listeners = event.getListenerList().getListeners(bi.busId);
        DirectCalls code = code(site, listeners, null, bi);
        if (code == null) return original.call(b, event);
        code.run(event, listeners, null);
        return event.isCanceled();
    }

    /** First call: checks the bus and eventbus' shape and resolves the bus's fields. False = always stock. */
    static synchronized boolean ready(IEventBus b) {
        if (b == bus) return true;
        if (initDone) return false;
        initDone = true;
        String[] why = new String[1];
        BusInternals bi = b == BusInternals.forgeBus() ? BusInternals.of(b, why) : null;
        if (bi == null) {
            enabled = false;
            LOGGER.warn("Bons and Furious: {} stays off ({}); Forge's events are posted as shipped", KEY, why[0] == null ? "posted to another bus" : why[0]);
            return false;
        }
        BI = bi;
        bus = b;
        return true;
    }

    /**
     * The code of this site's current array, or null while the stock loop is to be used. table: the guards of the array at a
     * forge_listener_prologue_guard site (the code reads the bits of the listeners it has a test for), else null.
     */
    static DirectCalls code(int site, IEventListener[] listeners, GuardTable table, BusInternals bi) {
        if ((++beat & 0xFFF) == 0) purge();
        State s = STATES[site];
        if (s == null || s.array.get() != listeners || s.table != table) s = change(site, listeners, table);
        DirectCalls code = s.code;
        if (code == null) {
            if (s.need == 0 || ++s.posts < s.need) return null;
            code = build(site, s, listeners, bi);
            if (code == null) return null;
        }
        if (VERIFY) verify(site, code, listeners);
        return code;
    }

    /** Another array at this site: the stock loop until it has been posted `need` times (0 = never: too short, or it failed). */
    private static State change(int site, IEventListener[] listeners, GuardTable table) {
        synchronized (LOCK) {
            State s = STATES[site];
            if (s != null && s.array.get() == listeners && s.table == table) return s;
            int need = listeners.length < FEWEST || BUILDS[site] < 0 ? 0 : (int) Math.min((long) first << Math.min(BUILDS[site], 20), MOST);
            STATES[site] = s = new State(listeners, table, need);
            return s;
        }
    }

    private static DirectCalls build(int site, State s, IEventListener[] listeners, BusInternals bi) {
        synchronized (LOCK) {
            if (s.code != null) return s.code;
            if (BUILDS[site] < 0) return null;
            try {
                boolean[] tested = null;
                if (s.table != null && s.table.guarded > 0) {
                    tested = new boolean[listeners.length];
                    for (int i = 0; i < tested.length; i++) tested[i] = s.table.guards[i] != null;
                }
                DirectCalls code = DirectCalls.make(bi, listeners, tested, VERIFY);
                BUILDS[site]++;
                s.code = code;
                if (!announced) {
                    announced = true;
                    LOGGER.info("Bons and Furious: {} applies (Forge's busiest events call their listeners directly; first: site {} with {} entries){}", KEY, site,
                            listeners.length, VERIFY ? " - verification on" : "");
                }
                if (LOGGER.isDebugEnabled()) LOGGER.debug("Bons and Furious: {}: code number {} for site {} ({} entries)", KEY, BUILDS[site], site, listeners.length);
                return code;
            } catch (Throwable t) {
                BUILDS[site] = -1;
                LOGGER.warn("Bons and Furious: {} could not write the code for site {} ({}); that event is posted as shipped", KEY, site, t.toString());
                return null;
            }
        }
    }

    /** Drops the code of arrays that are gone (their listeners must not stay alive at a site that stopped posting). */
    static void purge() {
        for (int i = 0; i < COUNT; i++) {
            State s = STATES[i];
            if (s != null && s.array.get() == null) {
                synchronized (LOCK) {
                    if (STATES[i] == s) STATES[i] = null;
                }
            }
        }
    }

    private static void verify(int site, DirectCalls code, IEventListener[] listeners) {
        boolean same = code.plan.same(new DirectCalls.Plan(listeners, code.bi.trackPhases));
        long n = VERIFIED.incrementAndGet();
        if (!same) {
            long d = DIFFERENT.incrementAndGet();
            if (d <= 20) LOGGER.warn("Bons and Furious: {} verify: the code of site {} differs from its listener array (#{})", KEY, site, d);
        }
        if (n >= 1000 && isPowerOfTen(n)) LOGGER.info("Bons and Furious: {} verify: {} posts checked, {} different", KEY, n, DIFFERENT.get());
    }

    private static boolean isPowerOfTen(long n) {
        while (n >= 10 && n % 10 == 0) n /= 10;
        return n == 1;
    }

    /** Harness only: forget the bus, every array and its code; write code after `posts` posts of an array. */
    static synchronized void harnessReset(boolean on, int posts) {
        synchronized (LOCK) {
            first = posts;
            bus = null;
            initDone = false;
            BI = null;
            enabled = on;
            for (int i = 0; i < COUNT; i++) {
                STATES[i] = null;
                BUILDS[i] = 0;
            }
        }
    }

    /** Harness only: whether this site runs its own code for the array, and how often code was written there (-1 = failed). */
    static boolean direct(int site, IEventListener[] listeners) {
        State s = STATES[site];
        return s != null && s.array.get() == listeners && s.code != null;
    }

    static int builds(int site) {
        return BUILDS[site];
    }

    static boolean holds(int site) {
        return STATES[site] != null;
    }
}