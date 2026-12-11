package bons.furious.mixin.immersiveengineering_veins;

import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import bons.furious.patch.immersiveengineering_veins.VeinGrid;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * immersiveengineering_vein_overlap_grid (Immersive Engineering 12.4.2-194 for Minecraft 1.21.1, Blu's License of Common Sense;
 * both sides; ported from the Forge switch for 10.2.0-183):
 * ExcavatorHandler.generatePotentialVein asks whether a new mineral vein would cross an existing one with
 * {@code MINERAL_VEIN_LIST.get(dimension).stream().anyMatch(predicate)} over every vein of the dimension. The
 * @WrapOperation on that anyMatch call answers from VeinGrid (the veins near the chunk, tested with the same predicate
 * object) and runs the original where the grid does not answer. Two @Inject hooks keep the grid in step: the head of
 * resetCache counts resets, and addVein, between its put and its resetCache call (inside Immersive Engineering's lock),
 * files the new vein. No Immersive Engineering code is carried: its own predicate decides. Ported to 1.21.1: the Level and
 * ChunkPos arguments are found by type (the 1.21.1 method also takes a WorldGenLevel, another type); Mojang names.
 */
@Mixin(targets = "blusunrize.immersiveengineering.api.excavator.ExcavatorHandler", remap = false)
public abstract class ExcavatorVeinGridMixin {
    @WrapOperation(method = "generatePotentialVein", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;anyMatch(Ljava/util/function/Predicate;)Z"))
    private static boolean bons$veinGrid(Stream<MineralVein> stream, Predicate<? super MineralVein> predicate, Operation<Boolean> original,
                                         @Local(argsOnly = true) Level level, @Local(argsOnly = true) ChunkPos chunk) {
        ResourceKey<Level> dimension = level.dimension();
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        @SuppressWarnings("unchecked")
        int grid = VeinGrid.test(dimension, ExcavatorHandler.getMineralVeinList().get(dimension), minX, minZ, (Predicate<Object>) (Predicate<?>) predicate);
        if (grid < 0) return original.call(stream, predicate);
        if (VeinGrid.VERIFY) {
            boolean scan = original.call(stream, predicate);
            VeinGrid.compare(grid, scan, dimension, minX, minZ);
            return scan;
        }
        return grid == 1;
    }

    @Inject(method = "resetCache", at = @At("HEAD"))
    private static void bons$veinGridReset(CallbackInfo ci) {
        VeinGrid.reset();
    }

    @Inject(method = "addVein", at = @At(value = "INVOKE", target = "Lblusunrize/immersiveengineering/api/excavator/ExcavatorHandler;resetCache()V"))
    private static void bons$veinGridAdded(ResourceKey<Level> dimension, MineralVein vein, CallbackInfo ci) {
        VeinGrid.added(dimension, vein);
    }
}
