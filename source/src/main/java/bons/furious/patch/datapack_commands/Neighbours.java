package bons.furious.patch.datapack_commands;

import bons.pure.terrain.MixinCensus;
import com.mojang.logging.LogUtils;
import java.util.Set;
import org.slf4j.Logger;

/** Group datapack_commands (since 1.1.4): does another mod change a class whose behaviour a switch relies on? Mixins that were read, and accessor-only ones, do not count. */
final class Neighbours {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Architectury 13.0.11, client only: adds the methods of its client command source, changes nothing that is there. */
    private static final Set<String> READ = Set.of("dev.architectury.mixin.forge.client.MixinCommandSourceStack");

    private Neighbours() {
    }

    /** True when nobody unknown changes any of the classes; otherwise says so in the log, and the switch stays off. */
    static boolean clear(String key, Class<?>... types) {
        for (Class<?> type : types) {
            String who;
            try {
                who = MixinCensus.unknown(type, READ);
            } catch (LinkageError | RuntimeException e) {
                who = "something that cannot be read (" + e + ")";
            }
            if (who != null) {
                LOGGER.info("Bons and Furious: {} stands aside: {} also changes {}", key, who, type.getName());
                return false;
            }
        }
        return true;
    }
}