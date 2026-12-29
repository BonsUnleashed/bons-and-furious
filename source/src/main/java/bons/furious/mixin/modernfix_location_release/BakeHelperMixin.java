package bons.furious.mixin.modernfix_location_release;

import bons.furious.patch.modernfix_location_release.LocationRelease;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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
import org.embeddedt.modernfix.neoforge.dynresources.ModelBakeEventHelper;
import org.embeddedt.modernfix.neoforge.dynresources.ModelLocationBuilder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** modernfix_bake_location_release, ModernFix's helper: remembers what its list was made of, lets go of the list and makes it again on demand. See LocationRelease.
 * Ported to 1.21.1: ModernFix's package, model locations that hold their name, and the item model files as a fourth source. */
@Mixin(value = ModelBakeEventHelper.class, remap = false)
public abstract class BakeHelperMixin implements LocationRelease.Helper {
    @Shadow
    @Final
    @Mutable
    private Set<ModelResourceLocation> topLevelModelLocations;

    /** The four sources of the list in the order the constructor read them. Joining a world puts the registries in another order. */
    @Unique
    private Block[] bons$blocks;
    @Unique
    private ResourceLocation[] bons$blockNames, bons$itemNames, bons$fileNames;
    @Unique
    private ModelResourceLocation[] bons$modelKeys;
    /** While the constructor runs: the names only the item model files brought, in the order they were added. */
    @Unique
    private ArrayList<ResourceLocation> bons$newFileNames;

    /** The first Set.add in the loop over the item model files is the one into the list. */
    @WrapOperation(method = "lambda$new$2", require = 1, allow = 1, at = @At(value = "INVOKE", ordinal = 0,
            target = "Ljava/util/Set;add(Ljava/lang/Object;)Z"))
    private boolean bons$rememberFileName(Set<Object> list, Object location, Operation<Boolean> original) {
        boolean added = original.call(list, location);
        if (added && LocationRelease.ENABLED && location instanceof ModelResourceLocation model) {
            if (this.bons$newFileNames == null) this.bons$newFileNames = new ArrayList<>();
            this.bons$newFileNames.add(model.id());
        }
        return added;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void bons$rememberSources(Map<ModelResourceLocation, BakedModel> modelRegistry, CallbackInfo ci) {
        if (!LocationRelease.ENABLED) return;
        ArrayList<Block> blocks = new ArrayList<>();
        ArrayList<ResourceLocation> names = new ArrayList<>();
        for (Map.Entry<ResourceKey<Block>, Block> entry : BuiltInRegistries.BLOCK.entrySet()) {
            blocks.add(entry.getValue());
            names.add(entry.getKey().location());
        }
        this.bons$blocks = blocks.toArray(new Block[0]);
        this.bons$blockNames = names.toArray(new ResourceLocation[0]);
        this.bons$itemNames = BuiltInRegistries.ITEM.keySet().toArray(new ResourceLocation[0]);
        this.bons$modelKeys = modelRegistry.keySet().toArray(new ModelResourceLocation[0]);
        this.bons$fileNames = this.bons$newFileNames == null ? new ResourceLocation[0] : this.bons$newFileNames.toArray(new ResourceLocation[0]);
        this.bons$newFileNames = null;
    }

    @ModifyReturnValue(method = "wrapRegistry", at = @At("RETURN"))
    private Map<ModelResourceLocation, BakedModel> bons$remember(Map<ModelResourceLocation, BakedModel> map) {
        if (LocationRelease.ENABLED) LocationRelease.handedOut(map);
        return map;
    }

    @Override
    public synchronized Set<ModelResourceLocation> bons$allLocations() {
        Set<ModelResourceLocation> all = this.topLevelModelLocations;
        if (all == null) {
            all = new ObjectLinkedOpenHashSet<>(1 << 20);
            ModelLocationBuilder builder = new ModelLocationBuilder();
            for (int i = 0; i < this.bons$blocks.length; i++) builder.generateForBlock(all, this.bons$blocks[i], this.bons$blockNames[i]);
            for (ResourceLocation name : this.bons$itemNames) all.add(new ModelResourceLocation(name, "inventory"));
            for (ModelResourceLocation key : this.bons$modelKeys) all.add(key);
            for (ResourceLocation name : this.bons$fileNames) all.add(new ModelResourceLocation(name, "inventory"));
            this.topLevelModelLocations = all;
            LocationRelease.rebuilt();
        }
        return all;
    }

    @Override
    public boolean bons$isFullList(Set<ModelResourceLocation> locations) {
        return this.topLevelModelLocations == locations;
    }

    @Override
    public synchronized void bons$dropLocations() {
        this.topLevelModelLocations = null;
    }
}
