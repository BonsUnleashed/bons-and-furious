package bons.furious.mixin.dungeonnowloading_search;

import bons.furious.patch.dungeonnowloading_search.SearchScope;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Optional;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * dungeonnowloading_search_lazy_pieces (Dungeon Now Loading 2.2 and Minecraft 1.20.1; both sides): StructureCheck's
 * canCreateStructure (m_226755_) is the presence test of structure searches: structure.findValidGenerationPoint(context)
 * (m_262864_), then only isPresent(). The @WrapOperation marks the time this thread spends inside that call, so that
 * Dungeon Now Loading's structures can defer their piece assembly there (GenericJigsawLazyPiecesMixin, SearchScope). The call
 * itself and its answer are untouched. In verify mode a test in which an assembly was deferred is repeated as shipped from
 * an equal context and compared. No Minecraft code is carried.
 */
@Mixin(value = StructureCheck.class, remap = false)
public abstract class StructureCheckSearchScopeMixin {
    @WrapOperation(method = "m_226755_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;m_262864_(Lnet/minecraft/world/level/levelgen/structure/Structure$GenerationContext;)Ljava/util/Optional;"))
    private Optional<Structure.GenerationStub> bons$presenceTest(Structure structure, Structure.GenerationContext context,
                                                                 Operation<Optional<Structure.GenerationStub>> original) {
        if (!SearchScope.ACTIVE) return original.call(structure, context);
        int outer = SearchScope.enter();
        boolean deferred;
        Optional<Structure.GenerationStub> answer;
        try {
            answer = original.call(structure, context);
        } finally {
            deferred = SearchScope.exit(outer);
        }
        if (SearchScope.VERIFY && deferred) {
            // the same test as shipped, from an equal context: its random source starts from the same seed and chunk
            Structure.GenerationContext again = new Structure.GenerationContext(context.f_226621_(), context.f_226622_(), context.f_226623_(),
                    context.f_226624_(), context.f_226625_(), context.f_226627_(), context.f_226628_(), context.f_226629_(), context.f_226630_());
            Optional<Structure.GenerationStub> shipped;
            SearchScope.immediate(true);
            try {
                shipped = original.call(structure, again);
            } finally {
                SearchScope.immediate(false);
            }
            SearchScope.compare(answer.isPresent(), shipped.isPresent(), structure, context.f_226628_());
            return shipped;
        }
        return answer;
    }
}
