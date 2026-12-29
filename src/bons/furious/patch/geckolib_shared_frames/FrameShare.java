package bons.furious.patch.geckolib_shared_frames;

import com.eliotlash.mclib.math.Constant;
import com.eliotlash.mclib.math.IValue;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.keyframe.KeyframeStack;
import software.bernie.geckolib.core.molang.expressions.MolangValue;

/**
 * Bons and Furious switch geckolib_shared_keyframes (GeckoLib 4.8.4, client).
 *
 * GeckoLib builds one Keyframe object per axis and time stamp of every animation, each with its own number objects: 2.6
 * million in a large pack, two thirds of them the same as another one (mostly "stays at zero"). Keyframes are records, the
 * numbers inside are never changed after loading, and GeckoLib only reads both.
 *
 * While the animations load, keyframes with the same length, the same start and end numbers, the same easing and the same
 * easing arguments are replaced by the first of them. "Same" means the same bits; values that are formulas count as equal
 * only when they are the same object. The lists are trimmed to their size. The table is dropped when loading is over.
 * Runtime flag -Dbons_and_furious.geckolibSharedKeyframes=false. GeckoLib is MIT; none of its code is carried.
 */
public final class FrameShare {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.geckolibSharedKeyframes", "true"));
    private static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.memoryVerify");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int STRIPES = 64;
    private static volatile Table table;

    private FrameShare() {}

    public static Object begin() {
        return table = new Table();
    }

    /** Loading is over (or failed): the table goes, unless a newer reload has already put its own in place. */
    public static void end(Object mine) {
        Table t = (Table) mine;
        if (table == t) table = null;
        LOGGER.info("Bons and Furious: geckolib_shared_keyframes keeps {} of {} keyframes{}", t.kept.sum(), t.seen.sum(),
                VERIFY ? ", differences " + t.differences.sum() : "");
    }

    public static <T extends Keyframe<?>> KeyframeStack<T> share(KeyframeStack<T> stack) {
        Table t = table;
        if (t != null) {
            t.list(stack.xKeyframes());
            t.list(stack.yKeyframes());
            t.list(stack.zKeyframes());
        }
        return stack;
    }

    private static final class Table {
        final Stripe[] stripes = new Stripe[STRIPES];
        final Numbers[] numbers = new Numbers[STRIPES];
        final LongAdder seen = new LongAdder(), kept = new LongAdder(), differences = new LongAdder();

        Table() {
            for (int i = 0; i < STRIPES; i++) {
                stripes[i] = new Stripe();
                numbers[i] = new Numbers();
            }
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        void list(List<?> frames) {
            if (!(frames instanceof ObjectArrayList)) return;
            ObjectArrayList<Object> list = (ObjectArrayList<Object>) frames;
            int n = list.size();
            if (n == 0) return;
            for (int i = 0; i < n; i++) {
                if (list.get(i) instanceof Keyframe f && f.getClass() == Keyframe.class) list.set(i, frame(f));
            }
            list.trim();
            seen.add(n);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private Keyframe<?> frame(Keyframe f) {
            int h = SAME.hashCode(f);
            Stripe s = stripes[h >>> 26];
            synchronized (s) {
                Keyframe known = s.get(f);
                if (known != null) {
                    if (VERIFY && known != f && !known.toString().equals(f.toString())) differences.increment();
                    return known;
                }
            }
            List args = f.easingArgs();
            for (int i = 0, n = args.size(); i < n; i++) {
                Object v = args.get(i), c = number(v);
                if (c != v) args.set(i, c);
            }
            Keyframe own = new Keyframe(f.length(), number(f.startValue()), number(f.endValue()), f.easingType(), args);
            synchronized (s) {
                Keyframe known = s.addOrGet(own);
                if (known == own) kept.increment();
                return known;
            }
        }

        /** The first number object with these bits; anything that is not a plain number stays as it is. */
        private IValue number(Object v) {
            boolean wrapped = v instanceof MolangValue m && m.isConstant();
            if (!wrapped && (v == null || v.getClass() != Constant.class)) return (IValue) v;
            long bits = Double.doubleToRawLongBits(((IValue) v).get());
            Numbers n = numbers[(int) (mix(bits) >>> 58)];
            synchronized (n) {
                Long2ObjectOpenHashMap<IValue> map = !wrapped ? n.plain : ((MolangValue) v).isReturnValue() ? n.returned : n.wrapped;
                IValue known = map.putIfAbsent(bits, (IValue) v);
                return known == null ? (IValue) v : known;
            }
        }
    }

    private static final class Stripe extends ObjectOpenCustomHashSet<Keyframe<?>> {
        Stripe() {
            super(SAME);
        }
    }

    private static final class Numbers {
        final Long2ObjectOpenHashMap<IValue> plain = new Long2ObjectOpenHashMap<>(), wrapped = new Long2ObjectOpenHashMap<>(), returned = new Long2ObjectOpenHashMap<>();
    }

    private static long mix(long x) {
        x *= 0x9E3779B97F4A7C15L;
        x ^= x >>> 32;
        return x * 0xD6E8FEB86659FD93L;
    }

    /** 0 = no plain number, 1 = Constant, 2 = MolangValue around a Constant, 3 = the same with "return". */
    private static int kind(Object v) {
        if (v == null) return 0;
        if (v.getClass() == Constant.class) return 1;
        return v instanceof MolangValue m && m.isConstant() ? m.isReturnValue() ? 3 : 2 : 0;
    }

    static boolean sameValue(Object a, Object b) {
        if (a == b) return true;
        int k = kind(a);
        return k != 0 && k == kind(b) && Double.doubleToRawLongBits(((IValue) a).get()) == Double.doubleToRawLongBits(((IValue) b).get());
    }

    private static long valueHash(Object v) {
        int k = kind(v);
        return k == 0 ? System.identityHashCode(v) : Double.doubleToRawLongBits(((IValue) v).get()) + k;
    }

    static final Hash.Strategy<Keyframe<?>> SAME = new Hash.Strategy<>() {
        @Override
        public int hashCode(Keyframe<?> f) {
            if (f == null) return 0;
            long h = mix(Double.doubleToRawLongBits(f.length()));
            h = mix(h + valueHash(f.startValue()));
            h = mix(h + valueHash(f.endValue()));
            h = mix(h + System.identityHashCode(f.easingType()));
            List<?> args = f.easingArgs();
            for (int i = 0, n = args.size(); i < n; i++) h = mix(h + valueHash(args.get(i)));
            return (int) (h >>> 32);
        }

        @Override
        public boolean equals(Keyframe<?> a, Keyframe<?> b) {
            if (a == b) return true;
            if (a == null || b == null) return false;
            if (Double.doubleToRawLongBits(a.length()) != Double.doubleToRawLongBits(b.length()) || a.easingType() != b.easingType()
                    || !sameValue(a.startValue(), b.startValue()) || !sameValue(a.endValue(), b.endValue())) return false;
            List<?> x = a.easingArgs(), y = b.easingArgs();
            int n = x.size();
            if (n != y.size() || x.getClass() != y.getClass()) return false;
            for (int i = 0; i < n; i++) if (!sameValue(x.get(i), y.get(i))) return false;
            return true;
        }
    };
}
