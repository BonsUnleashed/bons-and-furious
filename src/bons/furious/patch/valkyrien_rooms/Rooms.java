package bons.furious.patch.valkyrien_rooms;

import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Switches and counters of the group valkyrien_rooms. -Dbons_and_furious.valkyrienRooms=false turns all parts off,
 * -Dbons_and_furious.valkyrienRooms.verify=true lets the original way run beside every answer and counts the differences.
 */
public final class Rooms {
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.valkyrienRooms.verify");
    /** not final: the test program switches between the two ways in one run */
    static boolean on = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.valkyrienRooms"));
    static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final Counter VERTICES = new Counter("valkyrien_room_vertices"), SECTIONS = new Counter("valkyrien_room_sections"), UNLOADS = new Counter("valkyrien_room_sections (unloading)"), VALUES = new Counter("valkyrien_room_values");
    /** events nobody would have read, removed on the client */
    public static final AtomicLong EVENTS = new AtomicLong();

    private Rooms() {
    }

    public static boolean on() {
        return on;
    }

    /** One line in the log at 1,000 answers and at every power of ten after it. */
    public static final class Counter {
        final String key;
        public final AtomicLong checked = new AtomicLong(), different = new AtomicLong();

        Counter(String key) {
            this.key = key;
        }

        public void count(String difference) {
            if (difference != null && this.different.incrementAndGet() <= 20) LOGGER.warn("Bons and Furious: {} verify: {}", this.key, difference);
            long n = this.checked.incrementAndGet();
            if (n >= 1000 && powerOfTen(n)) LOGGER.info("Bons and Furious: {} verify: {} answers checked, {} different", this.key, n, this.different.get());
        }
    }

    private static boolean powerOfTen(long n) {
        while (n % 10 == 0) n /= 10;
        return n == 1;
    }
}
