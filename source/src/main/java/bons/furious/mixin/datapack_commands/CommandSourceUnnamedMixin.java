package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.ConditionsFirst;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.CommandSigningContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.TaskChainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * vanilla_execute_conditions_first (server side incl. the integrated server): a copy of a command source for another entity that keeps the old source's name fields instead of working
 * out the entity's. Used only to ask conditions that do not read a name; the sources that commands run with come from withEntity as always. Adds methods only.
 */
@Mixin(value = CommandSourceStack.class, remap = false)
public abstract class CommandSourceUnnamedMixin implements ConditionsFirst.Unnamed {
    @Shadow
    @Final
    public CommandSource source;
    @Shadow
    @Final
    private Vec3 worldPosition;
    @Shadow
    @Final
    private ServerLevel level;
    @Shadow
    @Final
    private int permissionLevel;
    @Shadow
    @Final
    private String textName;
    @Shadow
    @Final
    private Component displayName;
    @Shadow
    @Final
    private MinecraftServer server;
    @Shadow
    @Final
    private boolean silent;
    @Shadow
    @Final
    private Entity entity;
    @Shadow
    @Final
    private CommandResultCallback resultCallback;
    @Shadow
    @Final
    private EntityAnchorArgument.Anchor anchor;
    @Shadow
    @Final
    private Vec2 rotation;
    @Shadow
    @Final
    private CommandSigningContext signingContext;
    @Shadow
    @Final
    private TaskChainer chatMessageChainer;

    @Invoker("<init>")
    private static CommandSourceStack bons$make(CommandSource source, Vec3 position, Vec2 rotation, ServerLevel level, int permission, String text, Component name, MinecraftServer server,
                                                Entity entity, boolean silent, CommandResultCallback callback, EntityAnchorArgument.Anchor anchor, CommandSigningContext signing,
                                                TaskChainer chainer) {
        throw new AssertionError();
    }

    @Override
    public CommandSourceStack bons$unnamed(Entity entity) {
        if (this.entity == entity) return (CommandSourceStack) (Object) this;
        return bons$make(this.source, this.worldPosition, this.rotation, this.level, this.permissionLevel, this.textName, this.displayName, this.server, entity, this.silent, this.resultCallback,
                this.anchor, this.signingContext, this.chatMessageChainer);
    }
}
