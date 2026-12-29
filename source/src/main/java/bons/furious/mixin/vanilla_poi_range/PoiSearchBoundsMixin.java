package bons.furious.mixin.vanilla_poi_range;

import bons.furious.patch.vanilla_poi_range.PoiColumns;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_poi_search_bounds (Minecraft 1.21.1; both sides), part 1 of 2.
 *
 * getInSquare hands every chunk column of a square around the position to getInChunk, which reads all sections
 * of the column from the bottom of the world to the top; the records too far away are thrown out afterwards. The function
 * that turns a column into records is wrapped here: PoiColumns asks only for the sections that can hold a record the
 * following filters keep. getInRange, which keeps a ball, tells it so through a mark that only the calling
 * thread can see, for the time of its getInSquare call.
 *
 * Priority 1500: after the mods that replace these methods. Not applied while Radium's own ai.poi mixin does so
 * (PoiRangePlugin). Neither call is required: another mod that replaces one of the two methods altogether (Lithium does)
 * keeps its own search: PoiHooks sees that when the class is finished, and the wrapped calls hand everything on unchanged.
 * Without the first hook a search in a ball is treated as one in a square.
 *
 * Ported to 1.21.1: PoiManager's two methods are the same there; Valkyrien Skies has no 1.21.1 build, so its version of the
 * search is not known here.
 */
@Mixin(value = PoiManager.class, priority = 1500, remap = false)
public abstract class PoiSearchBoundsMixin {
    /** the thread that is inside getInRange's own getInSquare call right now; any other value means "a square search" */
    @Unique
    private Thread bons$inRange;

    @WrapOperation(method = "getInRange", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;getInSquare(Ljava/util/function/Predicate;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)Ljava/util/stream/Stream;"))
    private Stream<PoiRecord> bons$markRange(PoiManager self, Predicate<Holder<PoiType>> type, BlockPos pos, int distance, PoiManager.Occupancy occupancy,
            Operation<Stream<PoiRecord>> original) {
        this.bons$inRange = Thread.currentThread();
        try {
            return original.call(self, type, pos, distance, occupancy);
        } finally {
            this.bons$inRange = null;
        }
    }

    @WrapOperation(method = "getInSquare", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;flatMap(Ljava/util/function/Function;)Ljava/util/stream/Stream;"))
    private Stream<PoiRecord> bons$boundColumns(Stream<ChunkPos> columns, Function<ChunkPos, Stream<PoiRecord>> wholeColumn, Operation<Stream<PoiRecord>> original,
            Predicate<Holder<PoiType>> type, BlockPos pos, int distance, PoiManager.Occupancy occupancy) {
        return original.call(columns, PoiColumns.bounded((PoiManager) (Object) this, wholeColumn, type, pos, distance, occupancy,
                this.bons$inRange == Thread.currentThread()));
    }
}