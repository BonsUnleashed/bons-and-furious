package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.EmptyLevels;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_selector_empty_levels (server side incl. the integrated server): findEntitiesRaw's (m_245733_) two calls of addEntities (m_121154_), for the source's own level and for each
 * level of the server in turn. A selector without a box (f_121117_) leaves out a level whose list of loaded entities is empty. No Minecraft code is carried.
 */
@Mixin(value = EntitySelector.class, remap = false)
public abstract class EntitySelectorEmptyLevelsMixin {
    @Shadow
    @Final
    private AABB f_121117_;

    @WrapWithCondition(method = "m_245733_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/arguments/selector/EntitySelector;m_121154_(Ljava/util/List;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;Ljava/util/function/Predicate;)V"))
    private boolean bons$levelWorthAsking(EntitySelector self, List<Entity> found, ServerLevel level, Vec3 position, Predicate<Entity> predicate) {
        return this.f_121117_ != null || EmptyLevels.worthAsking(level);
    }
}