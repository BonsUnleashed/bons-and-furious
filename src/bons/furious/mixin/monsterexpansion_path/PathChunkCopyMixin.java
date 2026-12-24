package bons.furious.mixin.monsterexpansion_path;

import bons.furious.patch.monsterexpansion_path.PathChunkCopy;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.Map;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * monsterexpansion_path_chunk_copy (Monster Expansion 0.7.6): snapshotFrom keeps its height part; its section loop runs from the lowest section to
 * getMaxBuildHeight, so when we take the chunk the loop is given the lowest section as its end and the sections are filled at the end of the method
 * (PathChunkCopy.copy). No Monster Expansion code is carried: our own loop only.
 */
@Mixin(targets = "net.saksolm.monsterexpansion.entity.ai.control.PathfindingCore$CachedChunk", remap = false)
public abstract class PathChunkCopyMixin {
    @Shadow
    @Final
    private Map<Integer, long[]> sections;

    @ModifyExpressionValue(method = "snapshotFrom", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;m_151558_()I"))
    private int bons$noSectionLoop(int top, ChunkAccess chunk) {
        return PathChunkCopy.takes(chunk) ? chunk.m_141937_() : top;
    }

    @Inject(method = "snapshotFrom", at = @At("TAIL"))
    private void bons$copySections(ChunkAccess chunk, CallbackInfo ci) {
        if (PathChunkCopy.takes(chunk)) PathChunkCopy.copy(chunk, this.sections);
        else if (PathChunkCopy.VERIFY) PathChunkCopy.verify(chunk, this.sections);
    }
}
