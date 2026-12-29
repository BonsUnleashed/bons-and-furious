package bons.furious.patch.valkyrien_state_share;

import com.mojang.logging.LogUtils;
import java.util.HashMap;
import org.slf4j.Logger;
import org.valkyrienskies.core.internal.physics.blockstates.VsiBlockState;

/**
 * Bons and Furious switch valkyrien_block_state_sharing (Valkyrien Skies 2.4.11, both sides).
 *
 * MassDatapackResolver.registerAllBlockStates describes every block state of the game with its own VsiBlockState, solid state,
 * liquid state and shape objects (its table per fluid state is read but never filled). A large pack has over a million block
 * states and only a few thousand different descriptions. All of them are immutable value classes whose equals and hashCode
 * cover every field, and the core's registry already gives equal ones the same block type number.
 *
 * While that method runs, the first description of every equal group is kept and stored for the other block states too; the
 * copies are dropped. The table lives only as long as the method (it runs again after a data pack reload).
 * Runtime flag -Dbons_and_furious.valkyrienBlockStateSharing=false; -Dbons_and_furious.memoryVerify=true compares each shared
 * description field by field through its text. No Valkyrien Skies code is carried.
 */
public final class StateShare {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.valkyrienBlockStateSharing", "true"));
    private static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.memoryVerify");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HashMap<VsiBlockState, VsiBlockState> pool;
    private static int seen, differences;

    private StateShare() {}

    public static synchronized void begin() {
        seen = differences = 0;
        pool = ENABLED ? new HashMap<>(1 << 14) : null;
    }

    public static synchronized VsiBlockState share(VsiBlockState state) {
        if (pool == null) return state;
        seen++;
        VsiBlockState first = pool.putIfAbsent(state, state);
        if (first == null) return state;
        if (VERIFY && !first.toString().equals(state.toString())) differences++;
        return first;
    }

    public static synchronized void end() {
        if (pool == null) return;
        LOGGER.info("Bons and Furious: valkyrien_block_state_sharing keeps {} descriptions for {} block states{}", pool.size(), seen,
                VERIFY ? ", differences " + differences : "");
        pool = null;
    }
}
