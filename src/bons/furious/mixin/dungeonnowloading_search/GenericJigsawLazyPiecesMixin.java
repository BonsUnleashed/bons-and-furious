package bons.furious.mixin.dungeonnowloading_search;

import bons.furious.patch.dungeonnowloading_search.SearchScope;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * dungeonnowloading_search_lazy_pieces (Dungeon Now Loading 2.2, "C0-1.0" in its mods.toml; both sides): GenericJigsawStructure's
 * addExtraSurfacePieces(context, stub) assembles the stub's whole jigsaw and a second one at once. Inside the presence test of
 * a structure search (SearchScope.deferring) the @Inject at its head returns a stub at the same position that calls this
 * very method when its pieces are asked for, and cancels; everywhere else, and for structures without an extra surface
 * pool, the method runs as shipped. No Dungeon Now Loading code is carried: its own method does the assembly.
 */
@Mixin(targets = "dev.hexnowloading.dungeonnowloading.world.structures.GenericJigsawStructure", remap = false)
public abstract class GenericJigsawLazyPiecesMixin {
    @Shadow
    @Final
    private Optional<Holder<StructureTemplatePool>> extraSurfacePool;

    @Shadow
    private Structure.GenerationStub addExtraSurfacePieces(Structure.GenerationContext context, Structure.GenerationStub generationStub) {
        throw new AbstractMethodError();
    }

    @Inject(method = "addExtraSurfacePieces", at = @At("HEAD"), cancellable = true)
    private void bons$deferPieces(Structure.GenerationContext context, Structure.GenerationStub generationStub,
                                  CallbackInfoReturnable<Structure.GenerationStub> cir) {
        if (!SearchScope.ACTIVE || !SearchScope.deferring() || this.extraSurfacePool.isEmpty()) return;
        cir.setReturnValue(SearchScope.defer(generationStub, () -> this.addExtraSurfacePieces(context, generationStub)));
    }
}
