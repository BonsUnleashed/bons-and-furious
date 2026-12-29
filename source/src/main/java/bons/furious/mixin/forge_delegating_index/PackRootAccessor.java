package bons.furious.mixin.forge_delegating_index;

import bons.furious.patch.forge_delegating_index.ResourceIndexes;
import java.nio.file.Path;
import net.minecraft.server.packs.PathPackResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * forge_delegating_resource_index, part 2 of 2: the root of a PathPackResources (for a mod file: the root of its jar), so ResourceIndexes
 * can read the pack's asset folder once. Changes nothing by itself.
 *
 * Ported to 1.21.1: a mod file's pack is Minecraft's own PathPackResources there, with a root path instead of a resolve method.
 */
@Mixin(value = PathPackResources.class, remap = false)
public interface PackRootAccessor extends ResourceIndexes.RootedPack {
    @Override
    @Accessor("root")
    Path bons$packRoot();
}
