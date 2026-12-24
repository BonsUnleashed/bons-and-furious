package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.AbsentTagSelector;
import bons.furious.patch.datapack_selectors.AbsentTags;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_selector_absent_tags (Minecraft 1.20.1 on Forge 47.4.28; server side incl. the integrated server): the tags of the selector's usable tag=!X options (set by
 * EntitySelectorParserTagMixin at parse time) and addEntities' (m_121154_) whole-level ServerLevel.getEntities call (m_261178_), whose type test gets those tags (AbsentTags.scan; same
 * predicate, list and limit). Priority 450 puts this wrapper inside vanilla_selector_tag_index's (500), so a scan that already has a tag list keeps it, and outside
 * vanilla_selector_score_gate's (400). require = 0: degrades to vanilla. No Minecraft code.
 */
@Mixin(value = EntitySelector.class, priority = 450, remap = false)
public abstract class EntitySelectorAbsentTagsMixin implements AbsentTagSelector {
    @Unique
    private String[] bons$absentTags;
    @Unique
    private AbsentTags.AbsentTagTest bons$absentTagTest;

    @Override
    public void bons$setAbsentTags(String[] tags) {
        this.bons$absentTags = tags;
    }

    @Override
    public String[] bons$absentTags() {
        return this.bons$absentTags;
    }

    @Override
    public AbsentTags.AbsentTagTest bons$absentTagTest() {
        return this.bons$absentTagTest;
    }

    @Override
    public void bons$setAbsentTagTest(AbsentTags.AbsentTagTest test) {
        this.bons$absentTagTest = test;
    }

    @WrapOperation(method = "m_121154_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;m_261178_(Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I)V"))
    private void bons$absentTagScan(ServerLevel level, EntityTypeTest<?, ?> test, Predicate<?> predicate, List<?> out, int limit, Operation<Void> original) {
        AbsentTags.scan(this, level, test, predicate, out, limit, original);
    }
}