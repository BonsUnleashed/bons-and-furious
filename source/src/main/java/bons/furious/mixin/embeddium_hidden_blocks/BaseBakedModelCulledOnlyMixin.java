package bons.furious.mixin.embeddium_hidden_blocks;

import bons.furious.patch.embeddium_hidden_blocks.HiddenBlocks;
import com.supermartijn642.fusion.model.types.base.BaseBakedModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * fusion_hidden_block_models (Fusion 1.3.15b+mc1.21.1, client): Fusion's base model (plain and connecting textures) answers
 * "face quads only" when it is exactly BaseBakedModel and its quad table holds no quad for the null side. getQuads
 * builds its answer for a side from that side's list alone (processQuads(quads.get(side), ...)), and the table is
 * fixed when the model is baked. Ported to 1.21.1: getQuads and the Quads record are unchanged where this reads them
 * (the lazy processor asks processQuads(quads.get(side), ...) for the requested side only).
 */
@Mixin(value = BaseBakedModel.class, remap = false)
public abstract class BaseBakedModelCulledOnlyMixin implements HiddenBlocks.CulledOnly {
    @Shadow @Final private BaseBakedModel.Quads quads;

    @Override
    public boolean bons$culledOnly() {
        return (Object) this.getClass() == BaseBakedModel.class && ((QuadsGetInvoker) (Object) this.quads).bons$get(null).isEmpty();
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
