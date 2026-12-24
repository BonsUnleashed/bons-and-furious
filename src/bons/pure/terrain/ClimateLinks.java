package bons.pure.terrain;

import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Hand-overs between the climate switches (since 1.1.4). Each switch lives in its own group and can be off on its own, so none
 * of them may name another's classes. The class that provides an entry sets it when it is first used; until then the entry is
 * null and there is nothing to hand over (no remembered search to forget, no remembered parts): what an entry says must never be needed.
 */
public final class ClimateLinks {
    /** vanilla_climate_search_repeat: this thread's remembered search no longer tells which leaf a tree holds. */
    public static volatile Runnable forgetSearch;
    /** vanilla_climate_sample_xz_parts: one of a climate sampler's six functions, from its remembered parts where it has them. */
    public static volatile Part part;

    /** index = the function's position in Climate.Sampler.sample (4 = depth); returns exactly what sample would use there. */
    @FunctionalInterface
    public interface Part {
        double compute(Object sampler, int index, DensityFunction function, DensityFunction.FunctionContext context);
    }

    private ClimateLinks() {
    }

    /** A tree's last leaf was changed without a search of this thread: a repeat of its previous search must run again. */
    public static void forget() {
        Runnable r = forgetSearch;
        if (r != null) r.run();
    }

    /** The climate depth sample() would use at this place. */
    public static double depth(Object sampler, DensityFunction depth, DensityFunction.FunctionContext context) {
        Part p = part;
        return p != null ? p.compute(sampler, 4, depth, context) : depth.m_207386_(context);
    }
}
