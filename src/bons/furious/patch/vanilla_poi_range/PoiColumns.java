package bons.furious.patch.vanilla_poi_range;

import bons.furious.mixin.vanilla_poi_range.SectionStorageRead;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch vanilla_poi_search_bounds (Minecraft 1.20.1; both sides; since 1.1.5): the records of one chunk
 * column for one search of beds, bells, work places, bee nests, portals and the other points of interest.
 *
 * What the game does. A search within d blocks reads every section, from the bottom of the world to its top, of every
 * chunk in a square of chunks that is one chunk wider on each side than d needs, and throws the records too far away out
 * afterwards. With d = 8 in a world 832 blocks high that is 9 columns of 52 sections, of which at most 8 can hold a record
 * that is kept.
 *
 * What this does. For each column, in the game's order:
 *  - no block of the column is within d of the position (x and z apart, for a search in a ball also together): no records.
 *    The lowest section is still asked for, as the game does first: that reads the column from disk when it is not in memory;
 *  - a search in a ball: only the sections within reach up and down, from low to high;
 *  - a search in a square: the whole column, by the game's own function.
 * The game's filters still run on every record, so a section too many never changes the result; a section too few would.
 * A record lies in the section that holds it (the game files it there by its position).
 *
 * Valkyrien Skies replaces the search: it adds the columns of the ships in range, which lie in the shipyard, and compares
 * the place the record has in the world. For such a column the ball is taken into the ship's own space (ShipBall).
 *
 * -Dbons_and_furious.poiSearchBounds=false switches it off at run time. -Dbons_and_furious.poiSearchBounds.verify=true
 * (verification runs only): the whole column is read as well, and every record left out must be one the following filters
 * throw away (VERIFIED, DIFFERENT; one INFO line per power of ten).
 */
public final class PoiColumns implements Function<ChunkPos, Stream<PoiRecord>> {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "vanilla_poi_search_bounds";
    /** not final: a harness compares both ways in one run */
    static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.poiSearchBounds", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.poiSearchBounds.verify");
    /** further out the game squares the distance in an int; nothing searches that far */
    static final int FARTHEST = 30000;
    public static final AtomicLong VERIFIED = new AtomicLong(), DIFFERENT = new AtomicLong(), LEFT_OUT = new AtomicLong(), SHIP_COLUMNS = new AtomicLong();
    private static volatile boolean announced;

    private final Function<ChunkPos, Stream<PoiRecord>> wholeColumn;
    private final SectionStorageRead storage;
    private final Predicate<Holder<PoiType>> type;
    private final PoiManager.Occupancy occupancy;
    private final BlockPos pos;
    private final int distance;
    private final boolean ball;
    private final int bottom;
    private final int top;
    /** the ball in the space of the ships in range; null without Valkyrien Skies */
    private final ShipBall ships;

    private PoiColumns(PoiManager manager, Function<ChunkPos, Stream<PoiRecord>> wholeColumn, Predicate<Holder<PoiType>> type, BlockPos pos, int distance,
            PoiManager.Occupancy occupancy, boolean ball) {
        this.wholeColumn = wholeColumn;
        this.storage = (SectionStorageRead) manager;
        this.type = type;
        this.occupancy = occupancy;
        this.pos = pos.m_7949_();                                       // immutable()
        this.distance = distance;
        this.ball = ball;
        LevelHeightAccessor height = this.storage.bons$readHeight();
        this.bottom = height.m_151560_();                               // getMinSection
        this.top = height.m_151561_();                                  // getMaxSection, exclusive
        this.ships = ShipBall.of(manager, this.pos, distance);
    }

    /** The function getInSquare gives its chunk columns to: the game's own one, or the bounded one around it. */
    public static Function<ChunkPos, Stream<PoiRecord>> bounded(PoiManager manager, Function<ChunkPos, Stream<PoiRecord>> wholeColumn, Predicate<Holder<PoiType>> type,
            BlockPos pos, int distance, PoiManager.Occupancy occupancy, boolean ball) {
        if (!enabled || PoiHooks.foreign != null || distance < 0 || distance > FARTHEST) return wholeColumn;
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} applies (point-of-interest searches read only the sections in reach){}", KEY, VERIFY ? " - verification on" : "");
        }
        return new PoiColumns(manager, wholeColumn, type, pos, distance, occupancy, ball);
    }

    @Override
    public Stream<PoiRecord> apply(ChunkPos column) {
        return VERIFY ? this.compared(column) : this.records(column);
    }

    /** null = no records (Stream.flatMap takes it for an empty stream). */
    private Stream<PoiRecord> records(ChunkPos column) {
        int x = column.f_45578_, z = column.f_45579_;
        long gapX = gap(x, this.pos.m_123341_()), gapZ = gap(z, this.pos.m_123343_()), d = this.distance;
        boolean near = gapX <= d && gapZ <= d;
        if (!near && this.ships != null) {
            Object ship = this.ships.shipAt(x, z);
            if (ship != null) {
                if (!this.ball) return this.wholeColumn.apply(column);
                double[] reach = this.ships.reach(ship);
                if (reach == null) return this.wholeColumn.apply(column);
                if ((x << 4) + 15 < reach[0] || (x << 4) > reach[1] || (z << 4) + 15 < reach[4] || (z << 4) > reach[5]) return this.none(x, z);
                return this.sections(x, z, (int) Math.floor(reach[2]) >> 4, (int) Math.ceil(reach[3]) >> 4);
            }
        }
        if (!near) return this.none(x, z);
        if (!this.ball) return this.wholeColumn.apply(column);
        long left = d * d - gapX * gapX - gapZ * gapZ;                  // what is left for the height difference, squared
        if (left < 0) return this.none(x, z);
        int up = (int) Math.sqrt((double) left);                        // rounded down: heights are whole numbers
        int y = this.pos.m_123342_();
        return this.sections(x, z, y - up >> 4, y + up >> 4);
    }

    /** The blocks between a position and the nearest block of a chunk, along one axis; 0 = the position is inside. */
    static long gap(int chunk, int block) {
        long low = (long) chunk << 4;
        return block < low ? low - block : block > low + 15 ? block - low - 15 : 0;
    }

    private Stream<PoiRecord> none(int x, int z) {
        if (this.bottom < this.top) this.storage.bons$readSection(SectionPos.m_123209_(x, this.bottom, z));
        return null;
    }

    private Stream<PoiRecord> sections(int x, int z, int from, int to) {
        from = Math.max(from, this.bottom);
        to = Math.min(to, this.top - 1);
        if (from > to) return this.none(x, z);
        if (from == to) {
            Optional<?> section = this.storage.bons$readSection(SectionPos.m_123209_(x, from, z));
            return section.isPresent() ? ((PoiSection) section.get()).m_27304_(this.type, this.occupancy) : null;
        }
        return StreamSupport.stream(new Sections(this.storage, x, z, from, to), false).flatMap(s -> s.m_27304_(this.type, this.occupancy));
    }

    /** The sections of a column that exist, from low to high, each looked up when the search asks for it. */
    private static final class Sections extends Spliterators.AbstractSpliterator<PoiSection> {
        private final SectionStorageRead storage;
        private final int x, z, to;
        private int y;

        Sections(SectionStorageRead storage, int x, int z, int from, int to) {
            super(to - from + 1, Spliterator.ORDERED | Spliterator.NONNULL);
            this.storage = storage;
            this.x = x;
            this.z = z;
            this.y = from;
            this.to = to;
        }

        @Override
        public boolean tryAdvance(Consumer<? super PoiSection> action) {
            while (this.y <= this.to) {
                Optional<?> section = this.storage.bons$readSection(SectionPos.m_123209_(this.x, this.y++, this.z));
                if (section.isPresent()) {
                    action.accept((PoiSection) section.get());
                    return true;
                }
            }
            return false;
        }
    }

    /** Verification: both ways, and every record left out must fail the filters that follow. Returns the bounded records. */
    private Stream<PoiRecord> compared(ChunkPos column) {
        Stream<PoiRecord> bounded = this.records(column);
        List<PoiRecord> mine = bounded == null ? List.of() : bounded.toList();
        Stream<PoiRecord> whole = this.wholeColumn.apply(column);
        List<PoiRecord> all = whole == null ? List.of() : whole.toList();
        Iterator<PoiRecord> it = mine.iterator();
        PoiRecord next = it.hasNext() ? it.next() : null;
        boolean same = true;
        for (PoiRecord r : all) {
            if (r == next) next = it.hasNext() ? it.next() : null;
            else {
                LEFT_OUT.incrementAndGet();
                same &= !this.kept(r);
            }
        }
        same &= next == null;                                          // same records in the same order, none of our own
        if (this.ships != null && this.ships.shipAt(column.f_45578_, column.f_45579_) != null) SHIP_COLUMNS.incrementAndGet();
        long n = VERIFIED.incrementAndGet();
        if (!same) {
            long wrong = DIFFERENT.incrementAndGet();
            if (wrong <= 20) LOGGER.warn("Bons and Furious: {} verify: column {} around {} within {} differs ({} of {} records)", KEY, column, this.pos, this.distance, mine.size(), all.size());
        }
        if (n >= 1000 && powerOfTen(n)) LOGGER.info("Bons and Furious: {} verify: {} columns checked, {} different ({} records left out, {} columns of ships)", KEY, n,
                DIFFERENT.get(), LEFT_OUT.get(), SHIP_COLUMNS.get());
        return mine.stream();
    }

    /** What the filters after this function decide about a record. */
    private boolean kept(PoiRecord r) {
        BlockPos p = r.m_27257_();                                      // getPos
        double[] at = this.ships == null ? new double[] {p.m_123341_(), p.m_123342_(), p.m_123343_()} : this.ships.inWorld(p);
        double dx = at[0] - this.pos.m_123341_(), dy = at[1] - this.pos.m_123342_(), dz = at[2] - this.pos.m_123343_();
        if (Math.abs(dx) > this.distance || Math.abs(dz) > this.distance) return false;
        return !this.ball || dx * dx + dy * dy + dz * dz <= (double) this.distance * this.distance;
    }

    private static boolean powerOfTen(long n) {
        while (n >= 10 && n % 10 == 0) n /= 10;
        return n == 1;
    }
}