package bons.furious.patch.vanilla_light_sections;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.level.chunk.DataLayer;

/**
 * Verification of vanilla_light_section_copies (-Dbons_and_furious.lightSectionCopies.verify=true; verification runs only):
 * every table also keeps the map the game would have; every answer is compared with it, and every 64th copy in full.
 */
public final class LightCheck {
    public static final AtomicLong ANSWERS = new AtomicLong(), COPIES = new AtomicLong(), SECTIONS = new AtomicLong(), DIFFERENT = new AtomicLong();

    private LightCheck() {
    }

    static void get(Long2ObjectOpenHashMap<DataLayer> map, long key, DataLayer mine) {
        same(map.get(key), mine);
    }

    static void same(Object game, Object mine) {
        count(game == mine);
    }

    static void same(int game, int mine) {
        count(game == mine);
    }

    static void copied(LightSections from, Long2ObjectOpenHashMap<DataLayer> mine, Long2ObjectOpenHashMap<DataLayer> game) {
        if (COPIES.incrementAndGet() % 64 != 0) return;
        boolean same = mine.size() == game.size() && from.size() == game.size();
        for (long key : game.keySet()) same &= mine.get(key) == game.get(key);
        SECTIONS.addAndGet(game.size());
        count(same);
    }

    private static void count(boolean same) {
        long n = ANSWERS.incrementAndGet();
        if (!same) {
            long wrong = DIFFERENT.incrementAndGet();
            if (wrong <= 20) LightSections.LOGGER.warn("Bons and Furious: {} verify: a different answer", LightSections.KEY, new Throwable());
        }
        if (n >= 100000 && powerOfTen(n)) LightSections.LOGGER.info("Bons and Furious: {} verify: {} answers checked, {} different ({} copies, {} sections compared in full)", LightSections.KEY, n,
                DIFFERENT.get(), COPIES.get(), SECTIONS.get());
    }

    private static boolean powerOfTen(long n) {
        while (n >= 10 && n % 10 == 0) n /= 10;
        return n == 1;
    }
}
