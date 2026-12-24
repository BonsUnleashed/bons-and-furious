package bons.furious.mixin.datapack_commands;

import bons.furious.patch.datapack_commands.ConditionsFirst;
import com.mojang.brigadier.ResultConsumer;
import java.util.function.IntConsumer;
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
 * out the entity's. Used only to ask conditions that do not read a name; the sources that commands run with come from withEntity (m_81329_) as always. Adds methods only.
 */
@Mixin(value = CommandSourceStack.class, remap = false)
public abstract class CommandSourceUnnamedMixin implements ConditionsFirst.Unnamed {
    @Shadow
    @Final
    private CommandSource f_81288_;
    @Shadow
    @Final
    private Vec3 f_81289_;
    @Shadow
    @Final
    private ServerLevel f_81290_;
    @Shadow
    @Final
    private int f_81291_;
    @Shadow
    @Final
    private String f_81292_;
    @Shadow
    @Final
    private Component f_81293_;
    @Shadow
    @Final
    private MinecraftServer f_81294_;
    @Shadow
    @Final
    private boolean f_81295_;
    @Shadow
    @Final
    private Entity f_81296_;
    @Shadow
    @Final
    private ResultConsumer<CommandSourceStack> f_81297_;
    @Shadow
    @Final
    private EntityAnchorArgument.Anchor f_81298_;
    @Shadow
    @Final
    private Vec2 f_81299_;
    @Shadow
    @Final
    private CommandSigningContext f_230878_;
    @Shadow
    @Final
    private TaskChainer f_241659_;
    @Shadow
    @Final
    private IntConsumer f_279552_;

    @Invoker("<init>")
    private static CommandSourceStack bons$make(CommandSource source, Vec3 position, Vec2 rotation, ServerLevel level, int permission, String text, Component name, MinecraftServer server,
                                                Entity entity, boolean silent, ResultConsumer<CommandSourceStack> consumer, EntityAnchorArgument.Anchor anchor,
                                                CommandSigningContext signing, TaskChainer chainer, IntConsumer returned) {
        throw new AssertionError();
    }

    @Override
    public CommandSourceStack bons$unnamed(Entity entity) {
        if (this.f_81296_ == entity) return (CommandSourceStack) (Object) this;
        return bons$make(this.f_81288_, this.f_81289_, this.f_81299_, this.f_81290_, this.f_81291_, this.f_81292_, this.f_81293_, this.f_81294_, entity, this.f_81295_, this.f_81297_,
                this.f_81298_, this.f_230878_, this.f_241659_, this.f_279552_);
    }

    @Override
    public ResultConsumer<CommandSourceStack> bons$listener() {
        return this.f_81297_;
    }
}