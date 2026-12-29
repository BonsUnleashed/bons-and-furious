package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.EmptyLevels;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** vanilla_selector_empty_levels: a level remembers the list of loaded entities that its whole-level scans walk (EmptyLevels.look finds it once). Only adds a field and this method. */
@Mixin(value = ServerLevel.class, remap = false)
public abstract class ServerLevelLoadedMixin implements EmptyLevels.Loaded {
    @Unique
    private Int2ObjectMap<?> bons$loadedList;

    @Override
    public Int2ObjectMap<?> bons$loaded() {
        Int2ObjectMap<?> list = this.bons$loadedList;
        return list != null ? list : (this.bons$loadedList = EmptyLevels.look((ServerLevel) (Object) this));
    }
}