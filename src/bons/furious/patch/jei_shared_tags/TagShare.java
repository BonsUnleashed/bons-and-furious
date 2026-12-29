package bons.furious.patch.jei_shared_tags;

import com.mojang.logging.LogUtils;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.slf4j.Logger;

/**
 * Bons and Furious switch jei_shared_item_tags (JEI 15.71.0.224, client).
 *
 * JEI keeps a private copy of the item data of every ingredient of every recipe. Most of them are the same few enchantment,
 * potion or tool tags over and over. The copy is never handed out: JEI copies it again for each ItemStack it builds, and
 * nothing in JEI changes it. So ingredients whose data is identical can keep one copy between them.
 *
 * Identical is strict: the same tag types, the same bits in float and double tags, and the same keys in the same order, so
 * an ItemStack built from the shared copy cannot be told from one built from an own copy. The table is fixed in size, holds
 * its tags weakly and may forget one; then a new copy is made, as before.
 * Runtime flag -Dbons_and_furious.jeiSharedItemTags=false. JEI is MIT; no JEI code is carried.
 */
public final class TagShare {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.jeiSharedItemTags", "true"));
    private static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.memoryVerify");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SLOTS = 1 << 14;
    private static final AtomicReferenceArray<WeakReference<CompoundTag>> TABLE = new AtomicReferenceArray<>(SLOTS);
    private static final LongAdder COPIES = new LongAdder(), SHARED = new LongAdder(), DIFFERENCES = new LongAdder();
    private static volatile CompoundTag last;
    private static volatile boolean announced;

    private TagShare() {}

    /** The shared copy with the content of tag. Never tag itself, unless it already is a shared copy. */
    public static CompoundTag copy(CompoundTag tag) {
        if (tag == last) return tag;   // the constructor asks again with what create() just got
        int h = tag.hashCode();
        int slot = (h ^ h >>> 14 ^ h >>> 23) & SLOTS - 1;
        WeakReference<CompoundTag> r = TABLE.get(slot);
        CompoundTag known = r == null ? null : r.get();
        if (known != null && (known == tag || same(known, tag))) {
            SHARED.increment();
            if (VERIFY && !(known.equals(tag) && known.toString().equals(tag.toString()))) DIFFERENCES.increment();
        } else {
            known = tag.m_6426_();
            COPIES.increment();
            TABLE.set(slot, new WeakReference<>(known));
            if (!announced) {
                announced = true;
                LOGGER.info("Bons and Furious: jei_shared_item_tags keeps identical item data of JEI's ingredients once");
            }
        }
        last = known;
        return known;
    }

    public static String counts() {
        return "copies " + COPIES.sum() + ", shared " + SHARED.sum() + (VERIFY ? ", differences " + DIFFERENCES.sum() : "");
    }

    /** Identical down to the bits and the order of the keys. */
    public static boolean same(Tag a, Tag b) {
        if (a == b) return true;
        if (a == null || b == null || a.getClass() != b.getClass()) return false;
        if (a instanceof CompoundTag ca) {
            CompoundTag cb = (CompoundTag) b;
            if (ca.m_128440_() != cb.m_128440_()) return false;
            Iterator<String> ka = ca.m_128431_().iterator(), kb = cb.m_128431_().iterator();
            while (ka.hasNext() && kb.hasNext()) {
                String k = ka.next();
                if (!k.equals(kb.next()) || !same(ca.m_128423_(k), cb.m_128423_(k))) return false;
            }
            return !ka.hasNext() && !kb.hasNext();
        }
        if (a instanceof ListTag la) {
            ListTag lb = (ListTag) b;
            if (la.size() != lb.size() || la.m_7264_() != lb.m_7264_()) return false;
            for (int i = 0, n = la.size(); i < n; i++) if (!same(la.get(i), lb.get(i))) return false;
            return true;
        }
        if (a instanceof FloatTag fa) return Float.floatToRawIntBits(fa.m_7057_()) == Float.floatToRawIntBits(((FloatTag) b).m_7057_());
        if (a instanceof DoubleTag da) return Double.doubleToRawLongBits(da.m_7061_()) == Double.doubleToRawLongBits(((DoubleTag) b).m_7061_());
        return a.equals(b);
    }
}
