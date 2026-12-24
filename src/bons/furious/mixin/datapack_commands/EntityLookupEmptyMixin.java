package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.EmptyLevels;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** vanilla_selector_empty_levels: hands out byId, the list EntityLookup.getEntities (m_260822_) walks. Only adds this one method. */
@Mixin(value = EntityLookup.class, remap = false)
public abstract class EntityLookupEmptyMixin implements EmptyLevels.Loaded {
    @Shadow
    @Final
    private Int2ObjectMap<?> f_156807_;

    @Override
    public Int2ObjectMap<?> bons$loaded() {
        return this.f_156807_;
    }
}