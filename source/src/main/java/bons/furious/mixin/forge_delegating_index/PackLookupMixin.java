package bons.furious.mixin.forge_delegating_index;

import bons.furious.patch.forge_delegating_index.ResourceIndexes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.io.InputStream;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.FallbackResourceManager;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_delegating_resource_index (Minecraft 1.21.1 with NeoForge 21.1, client resource packs only), part 1 of 2: the one question
 * FallbackResourceManager's walks put to each pack, "do you have this file?" (getResource, getResourceStack, and the search for a
 * file's .mcmeta behind getResource). A mod file that is known not to have the file is not asked; its answer would be null. The walk
 * itself, its order, the packs' filters and the pack that answers stay the game's.
 *
 * Priority 1500 and require = 0: with a mod that replaced one of these methods the switch has nothing to change there.
 *
 * Ported to 1.21.1: DelegatingPackResources, which held all mod files in one pack, does not exist there. Every mod file is a pack of
 * its own, so the walk over the mod files is the game's, and the hook sits in it.
 */
@Mixin(value = FallbackResourceManager.class, remap = false, priority = 1500)
public abstract class PackLookupMixin {
    @Shadow
    @Final
    public List<?> fallbacks;

    @Shadow
    @Final
    private String namespace;

    @Unique
    private volatile ResourceIndexes.Index bons$packIndex;

    @WrapOperation(method = {"getResource(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/Optional;",
            "getResourceStack(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/List;",
            "lambda$createStackMetadataFinder$4(Lnet/minecraft/resources/ResourceLocation;I)Lnet/minecraft/server/packs/resources/ResourceMetadata;"},
            require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/packs/PackResources;getResource(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/server/packs/resources/IoSupplier;"))
    private IoSupplier<InputStream> bons$askPacksWithTheFile(PackResources pack, PackType type, ResourceLocation location,
            Operation<IoSupplier<InputStream>> original, @Share("bons$packs") LocalRef<ResourceIndexes.Packs> packs) {
        ResourceIndexes.Packs ask = packs.get();   // the same location for every pack of one walk
        if (ask == null) packs.set(ask = bons$packsToAsk(type, location));
        if (ask.asks(pack)) return original.call(pack, type, location);
        return ResourceIndexes.VERIFY ? ResourceIndexes.compared(pack, location, original.call(pack, type, location)) : null;
    }

    @Unique
    private ResourceIndexes.Packs bons$packsToAsk(PackType type, ResourceLocation location) {
        int entries = this.fallbacks.size();
        if (!ResourceIndexes.enabled || type != PackType.CLIENT_RESOURCES || entries < ResourceIndexes.MIN_PACKS
                || !location.getNamespace().equals(this.namespace)) return ResourceIndexes.ALL;
        ResourceIndexes.Index index = this.bons$packIndex;
        if (index == null || index.entries() != entries) {
            synchronized (ResourceIndexes.class) {
                index = this.bons$packIndex;
                if (index == null || index.entries() != entries)
                    this.bons$packIndex = index = ResourceIndexes.index((FallbackResourceManager) (Object) this, this.namespace, entries);
            }
        }
        return index.packs(location.getPath());
    }
}
