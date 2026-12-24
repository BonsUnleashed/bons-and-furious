package bons.furious.mixin.forge_delegating_index;

import bons.furious.patch.forge_delegating_index.ResourceIndexes;
import java.nio.file.Path;
import net.minecraftforge.resource.PathPackResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * forge_delegating_resource_index, part 2 of 2: Forge's own protected PathPackResources.resolve (a mod-file pack overrides it with
 * a path inside its jar), so ResourceIndexes can read a mod file's asset folder once. Changes nothing by itself.
 */
@Mixin(value = PathPackResources.class, remap = false)
public interface ModFilePackInvoker extends ResourceIndexes.ModFilePack {
    @Override
    @Invoker("resolve")
    Path bons$resolve(String... paths);
}
