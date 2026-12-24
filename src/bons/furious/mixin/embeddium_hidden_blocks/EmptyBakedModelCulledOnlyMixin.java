package bons.furious.mixin.embeddium_hidden_blocks;

import bons.furious.patch.embeddium_hidden_blocks.HiddenBlocks;
import com.supermartijn642.fusion.model.EmptyBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * fusion_hidden_block_models (Fusion 1.3.14+a, client): Fusion's empty model has no quads at all.
 */
@Mixin(value = EmptyBakedModel.class, remap = false)
public abstract class EmptyBakedModelCulledOnlyMixin implements HiddenBlocks.CulledOnly {
    @Override
    public boolean bons$culledOnly() {
        return (Object) this.getClass() == EmptyBakedModel.class;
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
