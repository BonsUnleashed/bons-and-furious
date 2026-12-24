package bons.furious.mixin.embeddium_hidden_blocks;

import bons.furious.patch.embeddium_hidden_blocks.HiddenBlocks;
import java.util.List;
import net.minecraft.client.resources.model.SimpleBakedModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * embeddium_hidden_block_skip: a vanilla simple model answers "face quads only" when it is exactly SimpleBakedModel (a
 * subclass may build its quads differently) and its unculled list (f_119480_), the list getQuads returns for a null
 * side, is empty. The list is fixed when the model is baked.
 */
@Mixin(value = SimpleBakedModel.class, remap = false)
public abstract class SimpleBakedModelCulledOnlyMixin implements HiddenBlocks.CulledOnly {
    @Shadow @Final protected List<?> f_119480_;            // unculledFaces

    @Override
    public boolean bons$culledOnly() {
        return (Object) this.getClass() == SimpleBakedModel.class && this.f_119480_.isEmpty();
    }

    @Unique private byte bons$answer;

    @Override
    public byte bons$answer() {
        return this.bons$answer;
    }

    @Override
    public void bons$answer(byte answer) {
        this.bons$answer = answer;
    }
}
