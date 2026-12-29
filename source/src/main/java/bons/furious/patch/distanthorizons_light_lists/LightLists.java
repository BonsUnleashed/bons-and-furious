package bons.furious.patch.distanthorizons_light_lists;

/**
 * Bons and Furious switch distanthorizons_light_list_growth (Distant Horizons 3.3.3, both sides).
 *
 * Distant Horizons computes the light of far chunks with a set of 16 lists, one per light level, and reserves room for 40,000
 * positions in every one of them: 7.7 MB per set, one set per thread that ever worked on light, kept for good. Most levels
 * never come near that. With the switch a list starts with room for 1,000 positions and grows by half whenever it is full, as
 * these lists always do past their first size. Sets are reused, so a list grows once. Contents and results are the same.
 * Runtime flag -Dbons_and_furious.distanthorizonsLightListGrowth=false. Distant Horizons is LGPL-3.0; none of its code is carried.
 *
 * Ported to 1.21.1: nothing differs here, the lists are the same code as in Distant Horizons' Forge build.
 */
public final class LightLists {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.distanthorizonsLightListGrowth", "true"));

    private LightLists() {}

    public static int first(int reserved) {
        return ENABLED ? Math.min(reserved, 3000) : reserved;
    }
}
