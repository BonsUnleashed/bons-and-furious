package bons.furious.patch.vanilla_vertical_gradient;

import bons.furious.mixin.vanilla_vertical_gradient.LegacyFactorySeedAccessor;
import bons.furious.mixin.vanilla_vertical_gradient.XoroshiroFactorySeedAccessor;
import com.mojang.logging.LogUtils;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.slf4j.Logger;

/**
 * Bons and Furious switch vanilla_vertical_gradient_random (Minecraft 1.21.1, both sides).
 *
 * <p>The first nextFloat() of the random a positional factory makes for a block, computed from the factory's own seed without
 * making that random (a RandomSource, its generator and its Gaussian helper: three or four objects that live for one call).
 * nextFloat() is the top 24 bits of the generator's first output times 2^-24, and that output is a fixed formula of the seed:
 * one step of the 48-bit linear generator (LegacyRandomSource) or one xoroshiro128++ output (XoroshiroRandomSource). Nothing is
 * stored, so any number of world generation threads may call it.
 *
 * <p>Used only for the game's own two factory classes, by exact class. When the class is loaded each formula is compared with
 * the random the running game really makes, for {@value #CHECKS} seeds and positions; should another mod have changed the
 * game's random, that factory keeps the original way.
 *
 * <p>Ported to 1.21.1: both generators and both factories are the same there. C2ME replaces the legacy factory's at() with one that
 * gives the same numbers; the comparison at the start covers it.
 */
public final class PositionalFloat {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 2^-24, the constant both of the game's nextFloat methods multiply with. */
    private static final float UNIT = 5.9604645E-8F;
    private static final int CHECKS = 256;

    private static final boolean LEGACY = agrees("LegacyRandomSource"), XOROSHIRO = agrees("XoroshiroRandomSource");

    private PositionalFloat() {
    }

    /** True when {@link #at} may be asked about this factory. */
    public static boolean knows(PositionalRandomFactory factory) {
        Class<?> c = factory.getClass();
        return c == XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class ? XOROSHIRO
                : c == LegacyRandomSource.LegacyPositionalRandomFactory.class && LEGACY;
    }

    /** factory.at(x, y, z).nextFloat(), for a factory that {@link #knows} accepted. */
    public static float at(PositionalRandomFactory factory, int x, int y, int z) {
        long position = Mth.getSeed(x, y, z);
        if (factory instanceof XoroshiroFactorySeedAccessor xoroshiro) return xoroshiro(position ^ xoroshiro.bons$seedLo(), xoroshiro.bons$seedHi());
        return legacy(position ^ ((LegacyFactorySeedAccessor) factory).bons$seed());
    }

    /** new LegacyRandomSource(seed).nextFloat(): scramble the seed, one step, the top 24 of 48 bits. */
    static float legacy(long seed) {
        long state = ((seed ^ 0x5DEECE66DL) * 0x5DEECE66DL + 11L) & 0xFFFFFFFFFFFFL;
        return (float) (int) (state >> 24) * UNIT;
    }

    /** new XoroshiroRandomSource(lo, hi).nextFloat(): the first output's top 24 bits; an all-zero seed becomes the game's constants. */
    static float xoroshiro(long lo, long hi) {
        if ((lo | hi) == 0L) {
            lo = -7046029254386353131L;
            hi = 7640891576956012809L;
        }
        return (float) ((Long.rotateLeft(lo + hi, 17) + lo) >>> 40) * UNIT;
    }

    private static boolean agrees(String name) {
        boolean xoroshiro = name.startsWith("Xoroshiro");
        long seed = 0x243F6A8885A308D3L;
        try {
            for (int i = 0; i < CHECKS; i++) {
                long a = seed = seed * 6364136223846793005L + 1442695040888963407L, b = seed = seed * 6364136223846793005L + 1442695040888963407L;
                int x = (int) (a >> 40), y = (int) (b >> 55), z = (int) (b << 8 >> 40);
                PositionalRandomFactory f = xoroshiro ? new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(a, b)
                        : new LegacyRandomSource.LegacyPositionalRandomFactory(a);
                long p = Mth.getSeed(x, y, z) ^ a;
                float ours = xoroshiro ? xoroshiro(p, b) : legacy(p);
                if (Float.floatToRawIntBits(f.at(x, y, z).nextFloat()) != Float.floatToRawIntBits(ours)) {
                    LOGGER.warn("Bons and Furious: vanilla_vertical_gradient_random is not used for {}: another mod changed this random", name);
                    return false;
                }
            }
            return true;
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Bons and Furious: vanilla_vertical_gradient_random is not used for {}", name, e);
            return false;
        }
    }
}
