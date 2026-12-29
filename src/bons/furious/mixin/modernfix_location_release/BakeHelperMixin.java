package bons.furious.mixin.modernfix_location_release;

import bons.furious.patch.modernfix_location_release.LocationRelease;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import org.embeddedt.modernfix.forge.dynresources.ModelBakeEventHelper;
import org.embeddedt.modernfix.forge.dynresources.ModelLocationBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** modernfix_bake_location_release, ModernFix's helper: remembers what its list was made of, lets go of the list and makes it again on demand. See LocationRelease. */
@Mixin(value = ModelBakeEventHelper.class, remap = false)
public abstract class BakeHelperMixin implements LocationRelease.Helper {
    @Shadow
    @Final
    @Mutable
    private Set<ResourceLocation> topLevelModelLocations;

    /** The three sources of the list in the order the constructor read them. Joining a world puts the registries in another order. */
    @Unique
    private Block[] bons$blocks;
    @Unique
    private ResourceLocation[] bons$blockNames, bons$itemNames, bons$modelKeys;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void bons$rememberSources(Map<ResourceLocation, BakedModel> modelRegistry, CallbackInfo ci) {
        if (!LocationRelease.ENABLED) return;
        ArrayList<Block> blocks = new ArrayList<>();
        ArrayList<ResourceLocation> names = new ArrayList<>();
        for (Map.Entry<ResourceKey<Block>, Block> entry : BuiltInRegistries.f_256975_.m_6579_()) {
            blocks.add(entry.getValue());
            names.add(entry.getKey().m_135782_());
        }
        this.bons$blocks = blocks.toArray(new Block[0]);
        this.bons$blockNames = names.toArray(new ResourceLocation[0]);
        this.bons$itemNames = BuiltInRegistries.f_257033_.m_6566_().toArray(new ResourceLocation[0]);
        this.bons$modelKeys = modelRegistry.keySet().toArray(new ResourceLocation[0]);
    }

    @ModifyReturnValue(method = "wrapRegistry", at = @At("RETURN"))
    private Map<ResourceLocation, BakedModel> bons$remember(Map<ResourceLocation, BakedModel> map) {
        if (LocationRelease.ENABLED) LocationRelease.handedOut(map);
        return map;
    }

    @Override
    public synchronized Set<ResourceLocation> bons$allLocations() {
        Set<ResourceLocation> all = this.topLevelModelLocations;
        if (all == null) {
            all = new ObjectLinkedOpenHashSet<>(1 << 20);
            ModelLocationBuilder builder = new ModelLocationBuilder();
            for (int i = 0; i < this.bons$blocks.length; i++) builder.generateForBlock(all, this.bons$blocks[i], this.bons$blockNames[i]);
            for (ResourceLocation name : this.bons$itemNames) all.add(new ModelResourceLocation(name, "inventory"));
            for (ResourceLocation key : this.bons$modelKeys) all.add(key);
            this.topLevelModelLocations = all;
            LocationRelease.rebuilt();
        }
        return all;
    }

    @Override
    public boolean bons$isFullList(Set<ResourceLocation> locations) {
        return this.topLevelModelLocations == locations;
    }

    @Override
    public synchronized void bons$dropLocations() {
        this.topLevelModelLocations = null;
    }
}
