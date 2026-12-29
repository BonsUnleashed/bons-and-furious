package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.JigsawColumn;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Optional;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * lithostitched_jigsaw_biome_first (Lithostitched 1.8.1 with Minecraft 1.21.1 world generation).
 *
 * Structure.findValidGenerationPoint asks the structure for its place and then tests the biome there. While it asks a jigsaw structure, JigsawColumn knows that this
 * test is what the place is for. The call itself is unchanged.
 */
@Mixin(value = Structure.class, remap = false)
public abstract class StructurePlaceMixin {
    @WrapOperation(method = "findValidGenerationPoint", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;findGenerationPoint(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;)Ljava/util/Optional;"))
    private Optional<Structure.GenerationStub> bons$biomeTestFollows(Structure structure, Structure.GenerationContext context, Operation<Optional<Structure.GenerationStub>> original) {
        return JigsawColumn.asks(structure) ? JigsawColumn.around(context, () -> original.call(structure, context)) : original.call(structure, context);
    }
}
