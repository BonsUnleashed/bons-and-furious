package bons.furious.patch.biomancy_lazy_mounds;

import com.github.elenterius.biomancy.world.mound.MoundShape;
import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;

/**
 * Bons and Furious switch biomancy_lazy_mounds (Biomancy 2.9.8.1, server side of both).
 *
 * Biomancy stores each flesh mound of the world as a position and a few numbers and computes its rooms and outer shape, some
 * 700 objects and a quarter of a megabyte, whenever it reads one. Its store reads a page of neighbouring entries at a time and
 * keeps them, and it judges their size by the few stored numbers, so soon every mound of the world is in memory although only
 * those near a player are ever asked anything (1,376 mounds, 365 MB in our world).
 *
 * With the switch a mound that is read from the store keeps the stored numbers and computes its shape when something first
 * asks for it. The computation is Biomancy's own and depends on nothing but those numbers, so the shape is the same.
 * Runtime flag -Dbons_and_furious.biomancyLazyMounds=false. No Biomancy code is carried.
 */
public final class LazyMounds {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.biomancyLazyMounds", "true"));
    public static final AtomicInteger READ = new AtomicInteger(), BUILT = new AtomicInteger();
    private static final Logger LOGGER = LogUtils.getLogger();

    private LazyMounds() {}

    /** On MoundShape: a mound whose shapes are not computed yet. */
    public interface Lazy {
        void bons$later();
    }

    public static MoundShape later(MoundShape empty) {
        ((Lazy) (Object) empty).bons$later();
        if (READ.getAndIncrement() == 0) LOGGER.info("Bons and Furious: biomancy_lazy_mounds computes the shape of a stored mound when it is first needed");
        return empty;
    }
}
