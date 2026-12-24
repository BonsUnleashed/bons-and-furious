package bons.furious.mixin.datapack_selectors;

import bons.furious.patch.datapack_selectors.NameWatch;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * vanilla_selector_score_gate (Minecraft 1.20.1, both sides): EntityLookup.add (m_156814_) shows every entity that enters a level to
 * NameWatch, which ends the gate when one has its own getTags or getScoreboardName. The argument passes through unchanged.
 * require = 0: without it the gate never answers and every scan is vanilla's. No Minecraft code.
 */
@Mixin(value = EntityLookup.class, remap = false)
public abstract class EntityLookupWatchMixin {
    @ModifyVariable(method = "m_156814_", require = 0, at = @At("HEAD"), argsOnly = true)
    private EntityAccess bons$watchNames(EntityAccess entity) {
        NameWatch.added(entity);
        return entity;
    }
}
