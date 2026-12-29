package bons.furious.patch.model_variant_index;

import com.google.common.base.Splitter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * vanilla_model_variant_state_index (Minecraft 1.21.1 BlockStateModelLoader, client; our own logic, no Minecraft code
 * carried).
 *
 * While the block state loader reads a block's blockstate file, every "variants" entry ("facing=north,waterlogged=true") picks its
 * block states by running a predicate over ALL states of the block: entries x states predicate calls, each walking a property
 * map with getValue lookups. Blocks with hundreds of states and as many entries (furniture, roofs, stairs-like blocks; Every
 * Compat makes tens of thousands of them) turn that into one of the biggest loops of model loading.
 *
 * Here the original predicate is still built first (same parsing, same exceptions for a bad entry), then a predicate with
 * the same answers is returned: the block's states are indexed once per thread and block (per property, the states grouped
 * by the identical value object they hold), the entry's property values are read the way the original reads them (a later
 * part for the same property replaces an earlier one), and a state is selected when, for every listed property,
 * Objects.equals(the state's value, the entry's value) holds; the comparison is made once per value group, which is the same
 * comparison for every state in the group because they hold the same object. For a state that is not in the block's state
 * list (never seen in practice) the original predicate answers. Blocks with fewer than {@link #MIN_STATES} states keep the
 * original predicate.
 *
 * Rig flag (not a setting): -Dbons_and_furious.variantIndex.verify=true runs both predicates on every state of the block
 * for every entry and prints the count of differences at JVM exit ("Bons and Furious vanilla_model_variant_state_index: ...").
 *
 * Ported to 1.21.1: the loop and its parsing moved from ModelBakery.loadModel to BlockStateModelLoader.loadBlockStateDefinitions and
 * are otherwise the same. ModernFix's dynamic resources keep the last 100 original predicates; this index still answers for them.
 */
public final class VariantIndex {
    public static final int MIN_STATES = 16;
    private static final Splitter COMMA = Splitter.on(',');
    private static final Splitter EQUAL = Splitter.on('=').limit(2);
    private static final ThreadLocal<Index> LAST = new ThreadLocal<>();
    private static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.variantIndex.verify");
    private static final AtomicLong VARIANTS = new AtomicLong();
    private static final AtomicLong CHECKED = new AtomicLong();
    private static final AtomicLong DIFFERENT = new AtomicLong();

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println(
                    "Bons and Furious vanilla_model_variant_state_index: verify variants=" + VARIANTS.get() + " states_checked="
                            + CHECKED.get() + " different=" + DIFFERENT.get()), "Bons and Furious variant index verify"));
        }
    }

    private VariantIndex() {
    }

    /** The verify counters (rig flag only): variants compared, states checked, answers that differed. */
    public static String verifySummary() {
        return "verify=" + VERIFY + " variants=" + VARIANTS.get() + " states_checked=" + CHECKED.get() + " different=" + DIFFERENT.get();
    }

    /** Wraps BlockStateModelLoader.predicate(StateDefinition, String) inside the variants loop of loadBlockStateDefinitions. */
    public static Predicate<BlockState> predicate(StateDefinition<Block, BlockState> definition, String variant,
                                                  Operation<Predicate<BlockState>> original) {
        Predicate<BlockState> vanilla = original.call(definition, variant);
        List<BlockState> states = definition.getPossibleStates();
        if (states.size() < MIN_STATES) {
            return vanilla;
        }
        Index index = LAST.get();
        if (index == null || index.definition != definition) {
            index = new Index(definition, states);
            LAST.set(index);
        }
        BitSet match = index.match(definition, variant);
        if (match == null) {
            return vanilla;
        }
        Block block = definition.getOwner();
        Index idx = index;
        Predicate<BlockState> fast = state -> {
            if (state == null || !state.is(block)) {
                return false;
            }
            Integer i = idx.position.get(state);
            return i == null ? vanilla.test(state) : match.get(i);
        };
        if (VERIFY) {
            VARIANTS.incrementAndGet();
            for (BlockState s : states) {
                CHECKED.incrementAndGet();
                if (fast.test(s) != vanilla.test(s)) {
                    DIFFERENT.incrementAndGet();
                }
            }
        }
        return fast;
    }

    /** One block's states: the position of each state and, per property, the states grouped by the value object they hold. */
    static final class Index {
        final StateDefinition<Block, BlockState> definition;
        final IdentityHashMap<BlockState, Integer> position = new IdentityHashMap<>();
        final IdentityHashMap<Property<?>, List<Object[]>> groups = new IdentityHashMap<>();   // {value object, BitSet}
        final int size;

        Index(StateDefinition<Block, BlockState> definition, List<BlockState> states) {
            this.definition = definition;
            this.size = states.size();
            for (int i = 0; i < this.size; i++) {
                this.position.put(states.get(i), i);
            }
            for (Property<?> p : definition.getProperties()) {
                List<Object[]> values = new ArrayList<>();
                for (int i = 0; i < this.size; i++) {
                    Object v = states.get(i).getValue(p);
                    BitSet bits = null;
                    for (Object[] g : values) {
                        if (g[0] == v) {
                            bits = (BitSet) g[1];
                            break;
                        }
                    }
                    if (bits == null) {
                        bits = new BitSet(this.size);
                        values.add(new Object[]{v, bits});
                    }
                    bits.set(i);
                }
                this.groups.put(p, values);
            }
        }

        /**
         * The states the entry selects, or null when it cannot be indexed (then the original predicate is used). The entry is
         * read as the original reads it: comma parts; name and value split at the first '='; a part whose name is not a
         * property of the block, or that has no '=', adds nothing (the original has already thrown for every such part with
         * a non-empty name, so only empty names reach here); a later part for the same property replaces an earlier one.
         */
        BitSet match(StateDefinition<Block, BlockState> definition, String variant) {
            Map<Property<?>, Object> wanted = new IdentityHashMap<>();
            for (String part : COMMA.split(variant)) {
                Iterator<String> it = EQUAL.split(part).iterator();
                if (!it.hasNext()) {
                    continue;
                }
                String name = it.next();
                Property<?> property = definition.getProperty(name);
                if (property == null || !it.hasNext()) {
                    continue;
                }
                Object value = property.getValue(it.next()).orElse(null);
                if (value == null) {
                    return null;
                }
                wanted.put(property, value);
            }
            BitSet result = new BitSet(this.size);
            result.set(0, this.size);
            for (Map.Entry<Property<?>, Object> e : wanted.entrySet()) {
                List<Object[]> values = this.groups.get(e.getKey());
                if (values == null) {
                    return null;
                }
                BitSet selected = new BitSet(this.size);
                for (Object[] g : values) {
                    if (Objects.equals(g[0], e.getValue())) {
                        selected.or((BitSet) g[1]);
                    }
                }
                result.and(selected);
            }
            return result;
        }
    }
}
