package bons.furious.patch.distanthorizons_frame;

import bons.pure.terrain.MixinCensus;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventListener;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch distanthorizons_fog_color_once (Distant Horizons 3.3.3; client; since 1.1.4). Idea: ours.
 *
 * What Distant Horizons does. Every level-of-detail pass (solid and see-through, for the picture and again for the shader
 * pack's shadow map) first asks MinecraftRenderWrapper.getFogColor. That calls FogRenderer.setupColor with a view distance of
 * 1 - the biome colours around the camera, the sky, the weather and an event every fog mod listens to - and then returns
 * the colour RenderSystem holds, which setupColor does not touch. So four times per frame the same work, for its side effects.
 *
 * What the switch does. When the last setupColor call of the whole game was this very call (same camera object, position,
 * direction and entity, same level, partial tick, distance and darkness, on the render thread), its effects still stand and
 * the call is left out; only the GL clear colour, which other code sets too, is set again. Any other setupColor call - the
 * game's own at the start of every frame, a mod's - makes the next one count again ({@link #computing}).
 *
 * That is the same for every input as long as setupColor gives the same result when it is called twice in a row. It does,
 * except under water (it blends by the clock: always called) and where a mod moves a fade between two calls of one frame. So every
 * mixin on FogRenderer and every listener of ViewportEvent.ComputeFogColor has to be one that was read ({@link #MIXINS},
 * {@link #LISTENERS}; their code is held by the guard rows); with any other the switch stays out. One of those read keeps such a
 * fade: YUNG's Cave Biomes' sandstorm moves with every setupFog call, so its strength is compared as well. All other state they
 * use moves with client ticks, that is between frames. The same is asked of whoever changes what setupColor itself asks: the
 * sky's colour, rain, thunder and the time of day, a biome's colours and their mixing, the strength of night vision and the
 * darkness towards the void ({@link #ASKED}).
 *
 * Two more places are a mod's own code. A dimension may turn the biome's fog colour into another one: where that is more than a
 * formula ({@link DimensionFog}) every call is made. A fluid may colour the fog of a camera inside its block: with any fluid there
 * every call is made. And the colour the last call left in FogRenderer must still be there; somebody who writes to those fields
 * gets it computed again.
 *
 * Ported to 1.21.1: setupColor and the fog colour event work as before; the listeners are read from NeoForge's event bus
 * ({@link FogListeners}), and the mixins and listeners that count as read are the ones of the mods' 1.21.1 builds.
 *
 * -Dbons_and_furious.dhFogColorOnce=false switches it off. -Dbons_and_furious.dhFogColorOnce.verify=true (verification runs):
 * nothing is left out; a call that would have been is made and its three colour values and clear colour are compared with the
 * ones that stood (VERIFIED, DIFFERENT; one INFO line per power of ten).
 */
public final class FogColorOnce {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "distanthorizons_fog_color_once";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.dhFogColorOnce", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.dhFogColorOnce.verify");
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong();
    private static final String YUNG = "com.yungnickyoung.minecraft.yungscavebiomes.mixin.lost_caves.client.FogRendererMixin";
    /** Read: what each does in setupColor gives the same when done twice in a row (YUNG's: as long as its sandstorm has the same strength). */
    static final Set<String> MIXINS = Set.of(
            "com.seibel.distanthorizons.neoforge.mixins.client.MixinFogRenderer", "net.irisshaders.iris.mixin.MixinFogRenderer",
            "org.embeddedt.embeddium.impl.mixin.features.render.world.sky.BackgroundRendererMixin",
            "net.caffeinemc.mods.sodium.mixin.features.render.world.sky.FogRendererMixin", YUNG);
    /** Read as well: the mixins on what setupColor asks. Each answers by the tick, the partial tick and the camera. */
    static final Set<String> ASKED = Set.of(
            "org.embeddedt.embeddium.impl.mixin.features.render.world.sky.ClientWorldMixin",
            "net.caffeinemc.mods.sodium.mixin.features.render.world.sky.ClientLevelMixin",
            "net.irisshaders.iris.mixin.MixinGameRenderer_NightVisionCompat", "net.sweenus.simplyswords.mixin.client.WorldWeatherMixin");
    /** The listeners that were read, as {@link FogListeners} names them. */
    static final Set<String> LISTENERS = Set.of("blusunrize.immersiveengineering.client.ClientEventHandler.onFogColourUpdate");

    // render thread only
    private static boolean ours, cleared, stands, announced, checked, clean;
    private static Camera camera;
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);
    private static WeakReference<Entity> entity = new WeakReference<>(null);
    private static int distance, partial, darkness, xRot, yRot;
    private static long x, y, z, sandstorm;
    private static float red, green, blue, clearRed, clearGreen, clearBlue, clearAlpha;
    private static FogListeners listeners;
    private static WeakReference<EventListener[]> seen = new WeakReference<>(null);
    /** FogRenderer's fogRed, fogGreen and fogBlue. */
    private static VarHandle fogRed, fogGreen, fogBlue;
    /** The strength of the sandstorm of YUNG's Cave Biomes, null without it. */
    private static DoubleSupplier sandstorms;

    private FogColorOnce() {}

    /** Start of every FogRenderer.setupColor. */
    public static void computing() {
        if (!ours) stands = false;
    }

    /** setupColor's own RenderSystem.clearColor calls. */
    public static void clear(float r, float g, float b, float a) {
        clearRed = r;
        clearGreen = g;
        clearBlue = b;
        clearAlpha = a;
        cleared = true;
    }

    /** Every return of setupColor: the colour it leaves in FogRenderer. */
    public static void result(float r, float g, float b) {
        red = r;
        green = g;
        blue = b;
    }

    /** The FogRenderer.setupColor call in MinecraftRenderWrapper.getFogColor. */
    public static void setup(Camera c, float partialTick, ClientLevel l, int viewDistance, float dark, Operation<Void> original) {
        if (!enabled || !RenderSystem.isOnRenderThread() || !readable()) {
            stands = false;
            original.call(c, partialTick, l, viewDistance, dark);
            return;
        }
        boolean repeat = stands && same(c, partialTick, l, viewDistance, dark) && untouched();
        if (repeat && !VERIFY) {
            RenderSystem.clearColor(clearRed, clearGreen, clearBlue, clearAlpha);
            return;
        }
        float r = red, g = green, b = blue, cr = clearRed, cg = clearGreen, cb = clearBlue, ca = clearAlpha;
        stands = false;
        cleared = false;
        ours = true;
        try {
            original.call(c, partialTick, l, viewDistance, dark);
        } finally {
            ours = false;
        }
        if (repeat) verify(r == red && g == green && b == blue && cr == clearRed && cg == clearGreen && cb == clearBlue && ca == clearAlpha);
        if (!cleared || c.getFluidInCamera() == FogType.WATER || !steady(c, l)) return;
        remember(c, partialTick, l, viewDistance, dark);
        stands = true;
    }

    /** Would the game and the dimension give the same colour again? */
    private static boolean steady(Camera c, ClientLevel l) {
        return l.getFluidState(c.getBlockPosition()).isEmpty() && DimensionFog.steady(l.effects().getClass());
    }

    /** FogRenderer still holds the colour the last call left. */
    private static boolean untouched() {
        return (float) fogRed.get() == red && (float) fogGreen.get() == green && (float) fogBlue.get() == blue;
    }

    private static boolean same(Camera c, float partialTick, ClientLevel l, int viewDistance, float dark) {
        Vec3 p = c.getPosition();
        return c == camera && l == level.get() && c.getEntity() == entity.get() && viewDistance == distance && Float.floatToRawIntBits(partialTick) == partial
                && Float.floatToRawIntBits(dark) == darkness && Double.doubleToRawLongBits(p.x) == x && Double.doubleToRawLongBits(p.y) == y
                && Double.doubleToRawLongBits(p.z) == z && Float.floatToRawIntBits(c.getXRot()) == xRot && Float.floatToRawIntBits(c.getYRot()) == yRot
                && sandstorm() == sandstorm;
    }

    private static void remember(Camera c, float partialTick, ClientLevel l, int viewDistance, float dark) {
        camera = c;
        if (level.get() != l) level = new WeakReference<>(l);
        if (entity.get() != c.getEntity()) entity = new WeakReference<>(c.getEntity());
        distance = viewDistance;
        partial = Float.floatToRawIntBits(partialTick);
        darkness = Float.floatToRawIntBits(dark);
        Vec3 p = c.getPosition();
        x = Double.doubleToRawLongBits(p.x);
        y = Double.doubleToRawLongBits(p.y);
        z = Double.doubleToRawLongBits(p.z);
        xRot = Float.floatToRawIntBits(c.getXRot());
        yRot = Float.floatToRawIntBits(c.getYRot());
        sandstorm = sandstorm();
    }

    private static long sandstorm() {
        return sandstorms == null ? 0L : Double.doubleToRawLongBits(sandstorms.getAsDouble());
    }

    /** True while everybody who takes part in the fog colour is known (asked again whenever a listener comes or goes). */
    private static boolean readable() {
        if (!checked) {
            checked = true;
            clean = mixinsRead();
            if (clean) {
                try {
                    listeners = FogListeners.of(ViewportEvent.ComputeFogColor.class);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    LOGGER.info("Bons and Furious: {} steps aside: the event bus cannot be read ({})", KEY, e.toString());
                    clean = false;
                }
            }
        }
        if (!clean) return false;
        EventListener[] now = listeners == null ? null : listeners.array();   // null: harness only
        if (now != null && now != seen.get()) {
            String unread;
            try {
                unread = unread(listeners.names(now));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                unread = "a listener that cannot be read (" + e + ")";
            }
            if (unread != null) {
                LOGGER.info("Bons and Furious: {} steps aside: {} takes part in the fog colour and has not been checked", KEY, unread);
                clean = false;
                return false;
            }
            seen = new WeakReference<>(now);
        }
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} applies (Distant Horizons' passes of one frame share one fog colour){}", KEY, VERIFY ? " - verification on" : "");
        }
        return true;
    }

    /** The first listener nobody has read, null = all known. */
    static String unread(List<String> names) {
        for (String n : names) if (!LISTENERS.contains(n)) return n;
        return null;
    }

    private static boolean mixinsRead() {
        String unread = MixinCensus.unknown(FogRenderer.class, MIXINS), what = "FogRenderer";
        for (Asked a : Asked.values()) if (unread == null && (unread = MixinCensus.unknownAt(a.type, ASKED, false, a.names)) != null) what = a.what;
        if (unread != null) {
            LOGGER.info("Bons and Furious: {} steps aside: {} changes {} and has not been checked", KEY, unread, what);
            return false;
        }
        try {
            findColour(FogRenderer.class, "fogRed", "fogGreen", "fogBlue");
            if (MixinCensus.merged(FogRenderer.class).contains(YUNG)) sandstorms = sandstormOf(FogRenderer.class, FogRenderer.class.getClassLoader());
        } catch (Throwable t) {
            LOGGER.info("Bons and Furious: {} steps aside: the fog colour or a mod's fade of it is not readable ({})", KEY, t.toString());
            return false;
        }
        return true;
    }

    /** What setupColor asks at Distant Horizons' distance, except the dimension and the fluid: the class and the methods. */
    enum Asked {
        SKY(ClientLevel.class, "the sky's colour, the rain or the time of day", "getSkyColor", "getRainLevel", "getThunderLevel", "getTimeOfDay"),
        WEATHER(Level.class, "the rain or the time of day", "getRainLevel", "getThunderLevel", "getTimeOfDay"),
        BIOME(Biome.class, "a biome's colours", "getFogColor", "getSkyColor"),
        MIX(CubicSampler.class, "how the colours around the camera are mixed", "gaussianSampleVec3"),
        NIGHT(GameRenderer.class, "the strength of night vision", "getNightVisionScale"),
        VOID(ClientLevel.ClientLevelData.class, "the darkness towards the void", "getClearColorScale");

        final Class<?> type;
        final String what;
        final String[] names;

        Asked(Class<?> type, String what, String... names) {
            this.type = type;
            this.what = what;
            this.names = names;
        }
    }

    /** Finds the three static floats a colour is kept in. */
    static void findColour(Class<?> holder, String r, String g, String b) throws ReflectiveOperationException {
        MethodHandles.Lookup inside = MethodHandles.privateLookupIn(holder, MethodHandles.lookup());
        fogRed = inside.findStaticVarHandle(holder, r, float.class);
        fogGreen = inside.findStaticVarHandle(holder, g, float.class);
        fogBlue = inside.findStaticVarHandle(holder, b, float.class);
    }

    /** getFogLevel() of the sandstorm fog YUNG's mixin keeps in a static field of FogRenderer. */
    private static DoubleSupplier sandstormOf(Class<?> holder, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> type = Class.forName("com.yungnickyoung.minecraft.yungscavebiomes.client.render.sandstorm.SandstormFogRenderer", true, loader);
        Object found = null;
        for (Field f : holder.getDeclaredFields()) {
            if (f.getType() != type || !Modifier.isStatic(f.getModifiers())) continue;
            if (found != null) throw new NoSuchFieldException("two sandstorms");
            f.setAccessible(true);
            found = f.get(null);
        }
        if (found == null) throw new NoSuchFieldException("no sandstorm");
        MethodHandle level = MethodHandles.publicLookup().unreflect(type.getMethod("getFogLevel")).bindTo(found);
        return () -> {
            try {
                return (double) level.invokeExact();
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
        };
    }

    private static void verify(boolean equal) {
        long n = VERIFIED.incrementAndGet();
        if (!equal) {
            long d = DIFFERENT.incrementAndGet();
            if (d <= 20) LOGGER.warn("Bons and Furious: {} verify: a repeated fog colour differs (#{})", KEY, d);
        }
        long p = n;
        while (p >= 10 && p % 10 == 0) p /= 10;
        if (n >= 1000 && p == 1) LOGGER.info("Bons and Furious: {} verify: {} repeated calls checked, {} different", KEY, n, DIFFERENT.get());
    }

    /** Harness only: forget everything; `neighbours` = act as if every mixin and listener had been read. */
    static void harnessReset(boolean on, boolean neighbours) {
        enabled = on;
        ours = cleared = stands = false;
        checked = neighbours;
        clean = neighbours;
        camera = null;
        level = new WeakReference<>(null);
        entity = new WeakReference<>(null);
        seen = new WeakReference<>(null);
        fogRed = fogGreen = fogBlue = null;
        sandstorms = null;
        listeners = null;
    }
}
