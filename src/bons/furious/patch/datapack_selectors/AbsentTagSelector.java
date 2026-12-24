package bons.furious.patch.datapack_selectors;

/**
 * vanilla_selector_absent_tags (Minecraft 1.20.1, both sides, since 1.1.4): what an EntitySelector carries for scans with a tag=!X option (implemented by
 * bons.furious.mixin.datapack_selectors.EntitySelectorAbsentTagsMixin): the usable tags its parse found (null: none) and the last test built around its scan's type test.
 */
public interface AbsentTagSelector {
    void bons$setAbsentTags(String[] tags);

    String[] bons$absentTags();

    AbsentTags.AbsentTagTest bons$absentTagTest();

    void bons$setAbsentTagTest(AbsentTags.AbsentTagTest test);
}