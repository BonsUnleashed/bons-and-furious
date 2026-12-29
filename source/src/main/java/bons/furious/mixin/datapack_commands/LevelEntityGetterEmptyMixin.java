package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.EmptyLevels;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_selector_empty_levels: a level's entity getter hands out the list of the lookup that its whole-level scan (get) walks. Only adds this one method. */
@Mixin(value = LevelEntityGetterAdapter.class, remap = false)
public abstract class LevelEntityGetterEmptyMixin implements EmptyLevels.Loaded {
    @Shadow
    @Final
    private EntityLookup<?> visibleEntities;

    @Override
    public Int2ObjectMap<?> bons$loaded() {
        Object lookup = this.visibleEntities;
        return lookup != null && lookup.getClass() == EntityLookup.class && lookup instanceof EmptyLevels.Loaded known ? known.bons$loaded() : null;
    }
}