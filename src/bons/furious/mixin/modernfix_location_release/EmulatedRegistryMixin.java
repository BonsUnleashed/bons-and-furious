package bons.furious.mixin.modernfix_location_release;

import bons.furious.patch.modernfix_location_release.LocationRelease;
import com.google.common.collect.Sets;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.embeddedt.modernfix.forge.dynresources.ModelBakeEventHelper;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** modernfix_bake_location_release, the map a mod gets: lets go of the location list after the event. See LocationRelease. */
@Mixin(value = ModelBakeEventHelper.EmulatedModelRegistry.class, remap = false)
public abstract class EmulatedRegistryMixin implements LocationRelease.Registry {
    @Shadow
    @Final
    private Set<String> modIdsToInclude;

    @Shadow
    @Final
    @Mutable
    private Set<ResourceLocation> ourModelLocations;

    @Shadow
    @Final
    ModelBakeEventHelper this$0;

    @Unique
    private boolean bons$onlyOwnMods;

    @WrapOperation(method = {"keySet", "containsKey", "entrySet", "replaceAll"}, require = 4, at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lorg/embeddedt/modernfix/forge/dynresources/ModelBakeEventHelper$EmulatedModelRegistry;ourModelLocations:Ljava/util/Set;"))
    private Set<ResourceLocation> bons$locations(ModelBakeEventHelper.EmulatedModelRegistry self, Operation<Set<ResourceLocation>> original) {
        Set<ResourceLocation> locations = original.call(self);
        return locations != null ? locations : bons$again();
    }

    @Unique
    private synchronized Set<ResourceLocation> bons$again() {
        Set<ResourceLocation> locations = this.ourModelLocations;
        if (locations == null) {
            Set<ResourceLocation> all = bons$helper().bons$allLocations();
            Set<String> mods = this.modIdsToInclude;
            locations = this.bons$onlyOwnMods ? Sets.filter(all, loc -> mods.contains(loc.m_135827_())) : all;
            this.ourModelLocations = locations;
        }
        return locations;
    }

    @Override
    public LocationRelease.Helper bons$helper() {
        return (LocationRelease.Helper) (Object) this.this$0;
    }

    @Override
    public synchronized void bons$dropLocations() {
        if (this.ourModelLocations == null) return;
        this.bons$onlyOwnMods = !bons$helper().bons$isFullList(this.ourModelLocations);
        this.ourModelLocations = null;
    }
}
