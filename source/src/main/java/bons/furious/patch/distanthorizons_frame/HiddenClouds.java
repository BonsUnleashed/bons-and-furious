package bons.furious.patch.distanthorizons_frame;

import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericObjectRenderEvent;
import com.seibel.distanthorizons.core.render.renderer.RenderableBoxGroup;
import com.seibel.distanthorizons.coreapi.DependencyInjection.ApiEventInjector;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DHCompatInternal;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch distanthorizons_hidden_clouds (Distant Horizons 3.3.3 with Iris 1.8.12; client; since 1.1.4).
 * Idea: ours.
 *
 * What the two mods do. Distant Horizons keeps its clouds as 363 box groups. In every pass GlGenericObjectRenderer.render
 * works out each group's place, colour and visibility (preRender) and then asks the listeners of
 * DhApiBeforeGenericObjectRenderEvent whether to draw it. A shader pack that draws its own clouds switches those off
 * (dhClouds = off, or clouds = off): Iris' listener then cancels every cloud group, after all that work, twice per frame.
 *
 * What the switch does. At the start of a pass it asks what Iris' listener would ask (DHCompatInternal.avoidRenderingClouds).
 * If the answer is yes and that listener is the only one, a cloud group is not worked out; it is set inactive, which is what
 * Distant Horizons does with a cloud out of view, and the loop goes on. Beacon beams and other mods' boxes keep their path.
 *
 * When clouds are wanted again (shaders off, another pack) Distant Horizons' own preRender runs again. The clouds' drift is
 * speed times the time since the group's last run, so they come back where they would have been (to the rounding of the
 * summed float steps). Distant Horizons' debug line of active groups no longer counts the hidden clouds.
 *
 * Ported to 1.21.1: the listener is Iris' own; it asks the same question as Oculus' did on 1.20.1.
 *
 * -Dbons_and_furious.dhHiddenClouds=false switches it off. -Dbons_and_furious.dhHiddenClouds.verify=true (verification runs):
 * nothing is left out; every cloud group that would have been must be cancelled by the event if it is active (VERIFIED,
 * DIFFERENT; one INFO line per power of ten).
 */
public final class HiddenClouds {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "distanthorizons_hidden_clouds";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.dhHiddenClouds", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.dhHiddenClouds.verify");
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong();
    private static final String IRIS = "net.irisshaders.iris.compat.dh.LodRendererEvents$";
    // render thread only
    private static boolean hidden, announced, watched;

    private HiddenClouds() {}

    /** Start of GlGenericObjectRenderer.render. */
    public static void begin() {
        hidden = false;
        watched = false;
        if (!enabled) return;
        try {
            hidden = onlyIrisAsks() && cloudsOff();
        } catch (Throwable t) {
            enabled = false;
            LOGGER.warn("Bons and Furious: {} stays off ({})", KEY, t.toString());
        }
        if (hidden && !announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} applies (the shader pack hides Distant Horizons' clouds: they are not prepared){}", KEY, VERIFY ? " - verification on" : "");
        }
    }

    /** True when this group is a cloud nobody will see; it is then inactive and its preRender must not run. */
    public static boolean leaveOut(RenderableBoxGroup group) {
        watched = hidden && cloud(group.resourceLocationNamespace, group.resourceLocationPath);
        if (!watched || VERIFY) return false;
        group.active = false;
        return true;
    }

    /** Verification runs: the listeners' answer for the group last given to leaveOut. */
    public static void answered(boolean cancelled) {
        if (!VERIFY || !watched) return;
        watched = false;
        long n = VERIFIED.incrementAndGet();
        if (!cancelled) {
            long d = DIFFERENT.incrementAndGet();
            if (d <= 20) LOGGER.warn("Bons and Furious: {} verify: a cloud group that would have been left out was not cancelled (#{})", KEY, d);
        }
        long p = n;
        while (p >= 10 && p % 10 == 0) p /= 10;
        if (n >= 1000 && p == 1) LOGGER.info("Bons and Furious: {} verify: {} hidden cloud groups checked, {} different", KEY, n, DIFFERENT.get());
    }

    /** Distant Horizons' own cloud groups ("DistantHorizons:Clouds" in CloudRenderHandler). */
    static boolean cloud(String namespace, String path) {
        return "Clouds".equals(path) && "DistantHorizons".equals(namespace);
    }

    private static boolean onlyIrisAsks() {
        List<DhApiBeforeGenericObjectRenderEvent> all = ApiEventInjector.INSTANCE.getAll(DhApiBeforeGenericObjectRenderEvent.class);
        return all != null && all.size() == 1 && all.get(0) != null && all.get(0).getClass().getName().startsWith(IRIS);
    }

    /** LodRendererEvents.getInstance().avoidRenderingClouds(), the question of Iris' listener. */
    private static boolean cloudsOff() {
        return Iris.getPipelineManager().getPipeline().map(WorldRenderingPipeline::getDHCompat).map(DHCompat::getInstance).map(i -> (DHCompatInternal) i)
                .orElse(DHCompatInternal.SHADERLESS).avoidRenderingClouds();
    }
}
