package bons.furious.patch.distanthorizons_frame;

import bons.furious.guard.EventListeners;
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
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.IEventListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch distanthorizons_fog_color_once (Distant Horizons 3.3.2; client; since 1.1.4). Idea: ours.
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
 * {@link #LISTENERS}; their code is held by the guard rows); with any other the switch stays out. Of those read two keep such a
 * fade: YUNG's Cave Biomes' sandstorm moves with every setupFog call, so its strength is compared as well; Aquamirae's smoother
 * moves with every call once somebody has used its colour callback, so from then on every call is made. All other state they use
 * (biome skies, storms, boss effects) moves with client ticks, that is between frames. The same is asked of whoever changes what
 * setupColor itself asks: the sky's colour, rain, thunder and the time of day, a biome's colours and their mixing, the strength of
 * night vision and the darkness towards the void ({@link #ASKED}).
 *
 * Two more places are a mod's own code. A dimension may turn the biome's fog colour into another one: where that is more than a
 * formula ({@link DimensionFog}: The Bumblezone's moving tint) every call is made. A fluid may colour the fog of a camera inside
 * its block (fourteen mods' fluids do): with any fluid there every call is made. And the colour the last call left in FogRenderer
 * must still be there; somebody who writes to those fields gets it computed again.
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
    /** Read on 2026-12-23: what each does in setupColor gives the same when done twice in a row. */
    static final Set<String> MIXINS = Set.of(
            "dev.obscuria.aquamirae.mixin.client.MixinFogRenderer", "org.betterx.bclib.mixin.client.FogRendererMixin",
            "team.recrafted.blastfromthepast.mixin.client.FogRendererMixin", "bons.spaceprogram.compat.mixin.client.DustFogMixin",
            "org.valkyrienskies.clockwork.mixin.client.MixinFogRenderer", "org.dimdev.dimdoors.mixin.client.BackgroundRendererMixin",
            "com.seibel.distanthorizons.forge.mixins.client.MixinFogRenderer", "me.jellysquid.mods.sodium.mixin.features.render.world.sky.BackgroundRendererMixin",
            "net.azurune.runiclib.core.mixin.client.FogRendererMixin", "net.orcinus.galosphere.mixin.client.FogRendererMixin",
            "net.irisshaders.iris.mixin.MixinFogRenderer", "com.yungnickyoung.minecraft.yungscavebiomes.mixin.client.MixinFogRendererForge");
    /** Read as well: the mixins on what setupColor asks. Each answers by the tick, the partial tick and the camera, or (the sky's colour) the same until the next tick. */
    static final Set<String> ASKED = Set.of(
            "forge.me.thosea.badoptimizations.mixin.tick.MixinClientWorld", "com.github.alexmodguy.alexscaves.mixin.client.ClientLevelMixin",
            "me.jellysquid.mods.sodium.mixin.features.render.world.sky.ClientWorldMixin", "dev.obscuria.aquamirae.mixin.MixinLevel",
            "artifacts.mixin.item.wearable.nightvisiongoggles.client.GameRendererMixin", "com.finderfeed.fdbosses.mixin.GameRendererMixin",
            "net.irisshaders.iris.mixin.MixinGameRenderer_NightVisionCompat", "vazkii.botania.mixin.client.ClientLevelDataMixin");
    static final Set<String> LISTENERS = Set.of(
            "com.github.alexmodguy.alexscaves.client.event.__ClientEvents_fogColor_ComputeFogColor",
            "com.github.alexthe666.alexsmobs.client.event.__ClientEvents_onFogColor_ComputeFogColor",
            "team.recrafted.blastfromthepast.client.__ClientEventsHandler_modifyFogColor_ComputeFogColor",
            "net.lointain.cosmos.procedures.__ComputeFogProcedure_computeFogColor_ComputeFogColor",
            "com.benji.netherman.client.__ClientFogHandler_onFogColor_ComputeFogColor",
            "com.naterbobber.darkerdepths.events.client.__ClientForgeEvents_onFogColor_ComputeFogColor",
            "com.finderfeed.fdbosses.__BossClientEvents_onFogColor_ComputeFogColor",
            "net.orcinus.galosphere.events.__CameraEvents_computeFogColor_ComputeFogColor",
            "blusunrize.immersiveengineering.client.__ClientEventHandler_onFogColourUpdate_ComputeFogColor",
            "net.jadenxgamer.netherexp.event.__JNEClientEvents_fogColor_ComputeFogColor",
            "mekanism.client.__ClientTickHandler_onFogLighting_ComputeFogColor",
            "me.desht.pneumaticcraft.client.event.__ClientEventHandler_fogColorEvent_ComputeFogColor",
            "com.github.alexthe666.rats.client.events.__ForgeClientEvents_onFogColors_ComputeFogColor",
            // Macabre 1.0.1
            "com.curseforge.macabrefix.client.__MacabreAmbientClient_onFogColour_ComputeFogColor",
            "com.curseforge.macabrefix.client.__MacabreSunshower_onFogColour_ComputeFogColor",
            "com.curseforge.macabrefix.deadgod.client.__DgFxClient_onFogColour_ComputeFogColor");
    /** Bons Space Program is ours: its fog colours read values its own ticks set. */
    static final String OURS = "lambda in bons.spaceprogram.";
    private static final String AQUAMIRAE = "dev.obscuria.aquamirae.mixin.client.MixinFogRenderer", YUNG = "com.yungnickyoung.minecraft.yungscavebiomes.mixin.client.MixinFogRendererForge";

    // render thread only
    private static boolean ours, cleared, stands, announced, checked, clean;
    private static Camera camera;
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);
    private static WeakReference<Entity> entity = new WeakReference<>(null);
    private static int distance, partial, darkness, xRot, yRot;
    private static long x, y, z, sandstorm;
    private static float red, green, blue, clearRed, clearGreen, clearBlue, clearAlpha;
    private static ListenerList list;
    private static WeakReference<IEventListener[]> seen = new WeakReference<>(null);
    // Aquamirae: FogEvents.SET_COLOR and its smoother's "a colour was given once"; YUNG's Cave Biomes: the sandstorm's strength
    private static VarHandle callback, faded;
    private static Object smoother;
    /** FogRenderer's fogRed, fogGreen and fogBlue. */
    private static VarHandle fogRed, fogGreen, fogBlue;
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
        boolean repeat = stands && same(c, partialTick, l, viewDistance, dark) && untouched() && !fades();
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
        if (!cleared || c.m_167685_() == FogType.WATER || !steady(c, l)) return;
        remember(c, partialTick, l, viewDistance, dark);
        stands = true;
    }

    /** Would the game and the dimension give the same colour again? */
    private static boolean steady(Camera c, ClientLevel l) {
        return l.m_6425_(c.m_90588_()).m_76178_() && DimensionFog.steady(l.m_104583_().getClass());
    }

    /** FogRenderer still holds the colour the last call left. */
    private static boolean untouched() {
        return (float) fogRed.get() == red && (float) fogGreen.get() == green && (float) fogBlue.get() == blue;
    }

    private static boolean same(Camera c, float partialTick, ClientLevel l, int viewDistance, float dark) {
        Vec3 p = c.m_90583_();
        return c == camera && l == level.get() && c.m_90592_() == entity.get() && viewDistance == distance && Float.floatToRawIntBits(partialTick) == partial
                && Float.floatToRawIntBits(dark) == darkness && Double.doubleToRawLongBits(p.f_82479_) == x && Double.doubleToRawLongBits(p.f_82480_) == y
                && Double.doubleToRawLongBits(p.f_82481_) == z && Float.floatToRawIntBits(c.m_90589_()) == xRot && Float.floatToRawIntBits(c.m_90590_()) == yRot
                && sandstorm() == sandstorm;
    }

    private static void remember(Camera c, float partialTick, ClientLevel l, int viewDistance, float dark) {
        camera = c;
        if (level.get() != l) level = new WeakReference<>(l);
        if (entity.get() != c.m_90592_()) entity = new WeakReference<>(c.m_90592_());
        distance = viewDistance;
        partial = Float.floatToRawIntBits(partialTick);
        darkness = Float.floatToRawIntBits(dark);
        Vec3 p = c.m_90583_();
        x = Double.doubleToRawLongBits(p.f_82479_);
        y = Double.doubleToRawLongBits(p.f_82480_);
        z = Double.doubleToRawLongBits(p.f_82481_);
        xRot = Float.floatToRawIntBits(c.m_90589_());
        yRot = Float.floatToRawIntBits(c.m_90590_());
        sandstorm = sandstorm();
    }

    private static long sandstorm() {
        return sandstorms == null ? 0L : Double.doubleToRawLongBits(sandstorms.getAsDouble());
    }

    /** True once somebody has used Aquamirae's colour callback: its smoother then moves with every call. */
    private static boolean fades() {
        return callback != null && (callback.get() != null || (boolean) faded.get(smoother));
    }

    /** True while everybody who takes part in the fog colour is known (asked again whenever a listener comes or goes). */
    private static boolean readable() {
        if (!checked) {
            checked = true;
            clean = mixinsRead();
            list = EventListeners.list(ViewportEvent.ComputeFogColor.class);
            if (list == null && clean) {
                LOGGER.info("Bons and Furious: {} steps aside: the event bus cannot be read", KEY);
                clean = false;
            }
        }
        if (!clean) return false;
        IEventListener[] now = list == null ? null : EventListeners.array(list);   // null: harness only
        if (now != null && now != seen.get()) {
            String unread = unread(EventListeners.names(now));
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
        if (names == null) return "an unreadable event bus";
        for (String n : names) if (!LISTENERS.contains(n) && !n.startsWith(OURS)) return n;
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
            Set<String> merged = MixinCensus.merged(FogRenderer.class);
            findColour(FogRenderer.class, "f_109010_", "f_109011_", "f_109012_");
            findFades(merged.contains(AQUAMIRAE), merged.contains(YUNG) ? FogRenderer.class : null, FogRenderer.class.getClassLoader());
        } catch (Throwable t) {
            LOGGER.info("Bons and Furious: {} steps aside: the fog colour or a mod's fade of it is not readable ({})", KEY, t.toString());
            return false;
        }
        return true;
    }

    /** What setupColor asks at Distant Horizons' distance, except the dimension and the fluid: the class, and the running game's, Mojang's and Yarn's names of the methods. */
    enum Asked {
        SKY(ClientLevel.class, "the sky's colour, the rain or the time of day", "m_171660_", "getSkyColor", "m_46722_", "getRainLevel", "getRainGradient", "m_46661_", "getThunderLevel",
                "getThunderGradient", "m_46942_", "getTimeOfDay", "getSkyAngle"),
        WEATHER(Level.class, "the rain or the time of day", "m_46722_", "getRainLevel", "getRainGradient", "m_46661_", "getThunderLevel", "getThunderGradient", "m_46942_", "getTimeOfDay",
                "getSkyAngle"),
        BIOME(Biome.class, "a biome's colours", "m_47539_", "getFogColor", "m_47463_", "getSkyColor"),
        MIX(CubicSampler.class, "how the colours around the camera are mixed", "m_130038_", "gaussianSampleVec3", "sampleColor"),
        NIGHT(GameRenderer.class, "the strength of night vision", "m_109108_", "getNightVisionScale", "getNightVisionStrength"),
        VOID(ClientLevel.ClientLevelData.class, "the darkness towards the void", "m_205519_", "getClearColorScale", "getHorizonShadingRatio");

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

    /** Finds the two fades that move within a frame: Aquamirae's (true = it takes part) and YUNG's sandstorm in `holder` (null = not there). */
    static void findFades(boolean aquamirae, Class<?> holder, ClassLoader loader) throws ReflectiveOperationException {
        if (aquamirae) {
            Class<?> smooth = Class.forName("dev.obscuria.aquamirae.client.FogSmoother", true, loader), events = Class.forName("dev.obscuria.aquamirae.client.FogEvents", true, loader);
            Field one = smooth.getDeclaredField("INSTANCE");
            one.setAccessible(true);
            smoother = one.get(null);
            // unreflectVarHandle checks the access again and does not look at setAccessible: the lookup has to stand inside the class
            MethodHandles.Lookup me = MethodHandles.lookup();
            faded = MethodHandles.privateLookupIn(smooth, me).unreflectVarHandle(smooth.getDeclaredField("hadCustomColor"));
            callback = MethodHandles.privateLookupIn(events, me).unreflectVarHandle(events.getDeclaredField("SET_COLOR"));
        }
        if (holder != null) sandstorms = sandstormOf(holder, loader);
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
        smoother = null;
        callback = faded = fogRed = fogGreen = fogBlue = null;
        sandstorms = null;
        list = null;
    }
}
