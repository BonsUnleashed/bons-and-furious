package bons.furious.mixin.vanilla_chunk_marks;

import bons.furious.patch.vanilla_chunk_marks.ChunkMarks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * vanilla_chunk_load_marks_once (Minecraft 1.21.1, client): one mark per section for an arriving chunk. lambda$handleLevelChunkWithLight$3 is the
 * queued part of handleLevelChunkWithLight (light data, then enableChunkLight when the chunk is present). See ChunkMarks.
 *
 * Ported to 1.21.1: the lambda has another number, and the listener's Minecraft object is a field of its parent class now, so the level renderer comes
 * from Minecraft.getInstance(), the same object.
 */
@Mixin(value = ClientPacketListener.class, remap = false)
public abstract class ClientPacketListenerMarksMixin {
    @Shadow
    private ClientLevel level;

    @Unique
    private boolean bons$lightMarksFollow, bons$collect, bons$any;

    @Unique
    private int bons$low, bons$high;

    @WrapOperation(method = "lambda$handleLevelChunkWithLight$3", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;applyLightData(IILnet/minecraft/network/protocol/game/ClientboundLightUpdatePacketData;)V"),
            require = 1, allow = 1)
    private void bons$lightThenStatus(ClientPacketListener self, int x, int z, ClientboundLightUpdatePacketData data, Operation<Void> original) {
        this.bons$lightMarksFollow = ChunkMarks.ENABLED && this.level.getChunkSource().getChunk(x, z, false) != null;
        try {
            original.call(self, x, z, data);
        } finally {
            this.bons$lightMarksFollow = false;
        }
    }

    @WrapOperation(method = "readSectionList", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionDirtyWithNeighbors(III)V"), require = 1, allow = 1)
    private void bons$leaveLightMark(ClientLevel level, int x, int y, int z, Operation<Void> original) {
        if (this.bons$lightMarksFollow) ChunkMarks.leftOut(x, y, z);
        else original.call(level, x, y, z);
    }

    @WrapMethod(method = "enableChunkLight")
    private void bons$markOnce(LevelChunk chunk, int x, int z, Operation<Void> original) {
        if (!ChunkMarks.ENABLED) {
            original.call(chunk, x, z);
            return;
        }
        this.bons$collect = true;
        this.bons$any = false;
        try {
            original.call(chunk, x, z);
        } finally {
            this.bons$collect = false;
        }
        if (this.bons$any) ChunkMarks.markOnce(Minecraft.getInstance().levelRenderer, x, this.bons$low, this.bons$high, z);
    }

    @WrapOperation(method = "enableChunkLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionDirtyWithNeighbors(III)V"), require = 1, allow = 1)
    private void bons$collectStatusMark(ClientLevel level, int x, int y, int z, Operation<Void> original) {
        if (!this.bons$collect) {
            original.call(level, x, y, z);
            return;
        }
        ChunkMarks.leftOut(x, y, z);
        if (!this.bons$any) {
            this.bons$any = true;
            this.bons$low = this.bons$high = y;
        } else {
            if (y < this.bons$low) this.bons$low = y;
            if (y > this.bons$high) this.bons$high = y;
        }
    }
}
