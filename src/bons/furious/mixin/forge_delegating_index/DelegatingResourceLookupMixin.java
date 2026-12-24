package bons.furious.mixin.forge_delegating_index;

import bons.furious.patch.forge_delegating_index.ResourceIndexes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.resource.DelegatingPackResources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * forge_delegating_resource_index (Forge 47.4.28 on Minecraft 1.20.1, client only: Forge builds the "mod_resources" pack only for
 * client resource packs): DelegatingPackResources.getResource (m_214146_), its getCandidatePacks call. Forge's list is fetched
 * first, then ResourceIndexes leaves out the mod files that do not have the asked file. Forge's loop, our TrackworkResources
 * @Inject at its RETURN and CreativeCore's invoker are untouched. Priority 1500 and require = 0: with a mod that replaced
 * getResource the switch has nothing to change.
 */
@Mixin(value = DelegatingPackResources.class, remap = false, priority = 1500)
public abstract class DelegatingResourceLookupMixin {
    @Unique
    private volatile ResourceIndexes bons$resourceIndexes;

    @WrapOperation(method = "m_214146_", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/resource/DelegatingPackResources;getCandidatePacks(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/resources/ResourceLocation;)Ljava/util/List;"))
    private List<PackResources> bons$packsWithTheFile(DelegatingPackResources self, PackType type, ResourceLocation location, Operation<List<PackResources>> original) {
        List<PackResources> candidates = original.call(self, type, location);
        ResourceIndexes indexes = this.bons$resourceIndexes;
        if (indexes == null) this.bons$resourceIndexes = indexes = new ResourceIndexes();
        return indexes.filter(candidates, type, location);
    }
}
