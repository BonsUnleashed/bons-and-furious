package bons.furious.mixin.climate_trace;

import bons.furious.patch.climate_trace.ChasmBox;
import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.structure.structures.OceanMonumentStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * alexscaves_chasm_map_first (Alex's Caves 2.0.2, LGPL-3.0): MixinSquared @TargetHandler injection into Alex's Caves' OceanMonumentStructureMixin.ac_findGenerationPoint, merged into
 * OceanMonumentStructure.findGenerationPoint (m_214086_).
 *
 * Before an ocean monument is placed, Alex's Caves asks for all biomes within 29 blocks and keeps it away when the Abyssal Chasm is among them. That one question goes through
 * ChasmBox, which answers without a single look-up where Alex's Caves' own map has no cell of the chasm near. The handler itself is unchanged. require = 0: without Alex's Caves'
 * handler there is nothing to do. Priority 1500: applied after Alex's Caves' mixin.
 */
@Mixin(value = OceanMonumentStructure.class, priority = 1500, remap = false)
public abstract class MonumentChasmMixin {
    @TargetHandler(mixin = "com.github.alexmodguy.alexscaves.mixin.OceanMonumentStructureMixin", name = "ac_findGenerationPoint")
    @WrapOperation(method = "@MixinSquared:Handler", require = 0, expect = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/BiomeSource;m_183399_(IIIILnet/minecraft/world/level/biome/Climate$Sampler;)Ljava/util/Set;"))
    private Set<Holder<Biome>> bons$mapFirst(BiomeSource source, int x, int y, int z, int radius, Climate.Sampler sampler, Operation<Set<Holder<Biome>>> original) {
        return ChasmBox.around(source, x, y, z, radius, sampler, () -> original.call(source, x, y, z, radius, sampler));
    }
}
