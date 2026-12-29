package bons.furious.patch.create_cutting_names;

/**
 * Bons and Furious switch create_cutting_recipe_names (Create 6.0.10, both sides).
 *
 * Every time data packs load (opening a world, /reload), Create's RuntimeDataGenerator.cuttingRecipes tests the name of every
 * registered item against three regular expressions to find logs, stems and their stripped forms. The expressions start with
 * \w*, so each test tries every start position of the name, and nearly every item is neither.
 *
 * Each expression needs a fixed piece of text, so a name without it cannot match:
 *   STRIPPED_WOODS_PREFIX_REGEX  contains "stripped_" and ends with _log, wood, _stem, _hyphae or _block
 *   STRIPPED_WOOD_SUFFIX_REGEX   contains "_stripped"
 *   NON_STRIPPED_WOODS_REGEX     only a-z and _, does not start with "stripped_", and holds _log, _wood, _stem, _hyphae or
 *                                _block after at least one character
 * canMatch returns false only when none of the three can match; cuttingRecipes then does nothing for the item but two registry
 * lookups without effect. Every other name runs Create's own expressions. A name with a character that resource locations do
 * not allow always runs the original.
 *
 * Ported to 1.21.1: the three expressions of Create 6.0.10 are the same; the method builds its names with
 * ResourceLocation.withPrefix and withSuffix now, which has no effect on a name without a match.
 *
 * Runtime flag -Dbons_and_furious.createCuttingNames=false. Create is MIT; no Create code is carried.
 */
public final class CuttingNames {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.createCuttingNames", "true"));

    private CuttingNames() {}

    public static boolean canMatch(String path) {
        boolean lettersOnly = true;
        for (int i = 0, n = path.length(); i < n; i++) {
            char c = path.charAt(i);
            if (c >= 'a' && c <= 'z' || c == '_') continue;
            if (c >= '0' && c <= '9' || c == '/' || c == '.' || c == '-') lettersOnly = false;
            else return true;
        }
        return prefixForm(path) || suffixForm(path) || lettersOnly && plainForm(path);
    }

    /** Necessary for STRIPPED_WOODS_PREFIX_REGEX. */
    public static boolean prefixForm(String path) {
        return path.contains("stripped_")
                && (path.endsWith("_log") || path.endsWith("wood") || path.endsWith("_stem") || path.endsWith("_hyphae") || path.endsWith("_block"));
    }

    /** Necessary for STRIPPED_WOOD_SUFFIX_REGEX. */
    public static boolean suffixForm(String path) {
        return path.contains("_stripped");
    }

    /** Necessary for NON_STRIPPED_WOODS_REGEX, for a name of a-z and _ only. */
    private static boolean plainForm(String path) {
        return !path.startsWith("stripped_")
                && (path.indexOf("_log", 1) > 0 || path.indexOf("_wood", 1) > 0 || path.indexOf("_stem", 1) > 0
                        || path.indexOf("_hyphae", 1) > 0 || path.indexOf("_block", 1) > 0);
    }
}
