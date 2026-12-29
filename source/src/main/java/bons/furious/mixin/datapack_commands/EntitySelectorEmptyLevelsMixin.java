package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.EmptyLevels;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_selector_empty_levels (server side incl. the integrated server): findEntities' two calls of addEntities, for the source's own level and for each
 * level of the server in turn. A selector without a box leaves out a level whose list of loaded entities is empty. No Minecraft code is carried.
 *
 * Ported to 1.21.1: addEntities gets the box itself (1.20.1: the position, and the selector holds the box).
 */
@Mixin(value = EntitySelector.class, remap = false)
public abstract class EntitySelectorEmptyLevelsMixin {
    @WrapWithCondition(method = "findEntities", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/arguments/selector/EntitySelector;addEntities(Ljava/util/List;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)V"))
    private boolean bons$levelWorthAsking(EntitySelector self, List<Entity> found, ServerLevel level, AABB box, Predicate<Entity> predicate) {
        return box != null || EmptyLevels.worthAsking(level);
    }
}