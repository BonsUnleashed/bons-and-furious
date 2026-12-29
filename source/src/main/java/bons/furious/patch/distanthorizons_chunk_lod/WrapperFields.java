package bons.furious.patch.distanthorizons_chunk_lod;

import com.mojang.logging.LogUtils;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.core.wrapperInterfaces.chunk.ChunkLightStorage;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.slf4j.Logger;

/** The private fields of Distant Horizons 3.3.3's chunk wrapper that this group reads or sets. */
final class WrapperFields {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final MethodHandle LEVEL, BLOCK_LIGHT, SKY_LIGHT, SOLID, SET_SOLID, BLOCKING, SET_BLOCKING;
    static final boolean READY;

    static {
        MethodHandle[] h = new MethodHandle[7];
        boolean ready = false;
        try {
            Class<?> w = ChunkWrapper_neoforge.class;
            MethodHandles.Lookup in = MethodHandles.privateLookupIn(w, MethodHandles.lookup());
            h[0] = in.findGetter(w, "wrappedLevel", ILevelWrapper.class);
            h[1] = in.findGetter(w, "blockLightStorage", ChunkLightStorage.class);
            h[2] = in.findGetter(w, "skyLightStorage", ChunkLightStorage.class);
            h[3] = in.findGetter(w, "solidHeightMap", int[][].class);
            h[4] = in.findSetter(w, "solidHeightMap", int[][].class);
            h[5] = in.findGetter(w, "lightBlockingHeightMap", int[][].class);
            h[6] = in.findSetter(w, "lightBlockingHeightMap", int[][].class);
            ready = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.warn("Bons and Furious: Distant Horizons' chunk wrapper is not the one of 3.3.3 ({})", e.toString());
        }
        LEVEL = h[0];
        BLOCK_LIGHT = h[1];
        SKY_LIGHT = h[2];
        SOLID = h[3];
        SET_SOLID = h[4];
        BLOCKING = h[5];
        SET_BLOCKING = h[6];
        READY = ready;
    }

    private WrapperFields() {}

    static ILevelWrapper level(ChunkWrapper_neoforge w) {
        try {
            return (ILevelWrapper) LEVEL.invokeExact(w);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static ChunkLightStorage blockLight(ChunkWrapper_neoforge w) {
        try {
            return (ChunkLightStorage) BLOCK_LIGHT.invokeExact(w);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static ChunkLightStorage skyLight(ChunkWrapper_neoforge w) {
        try {
            return (ChunkLightStorage) SKY_LIGHT.invokeExact(w);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static int[][] solid(ChunkWrapper_neoforge w) {
        try {
            return (int[][]) SOLID.invokeExact(w);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static int[][] blocking(ChunkWrapper_neoforge w) {
        try {
            return (int[][]) BLOCKING.invokeExact(w);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static void heightMaps(ChunkWrapper_neoforge w, int[][] solid, int[][] blocking) {
        try {
            SET_SOLID.invokeExact(w, solid);
            SET_BLOCKING.invokeExact(w, blocking);
        } catch (Throwable t) {
            throw sneak(t);
        }
    }

    static RuntimeException sneak(Throwable t) {
        if (t instanceof RuntimeException e) return e;
        if (t instanceof Error e) throw e;
        return new IllegalStateException(t);
    }
}
