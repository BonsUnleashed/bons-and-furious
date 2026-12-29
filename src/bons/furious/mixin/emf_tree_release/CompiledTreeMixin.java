package bons.furious.mixin.emf_tree_release;

import bons.furious.patch.emf_tree_release.TreeRelease;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import traben.entity_model_features.models.animation.math.asm.ASMParser;
import traben.entity_model_features.models.animation.math.asm.ASMVariableHandler;
import traben.entity_model_features.models.animation.math.expression_tree.OldEMFAnimationHandler;

/** emf_expression_tree_release (Entity Model Features 3.2.4, client): a compiled animation lets go of its trees. See TreeRelease. */
@Mixin(value = ASMParser.class, remap = false)
public abstract class CompiledTreeMixin {
    @Inject(method = "compileOrNull", at = @At("RETURN"))
    private static void bons$dropTrees(OldEMFAnimationHandler animHandler, ASMVariableHandler varNames, CallbackInfoReturnable<Object> cir) {
        if (TreeRelease.ENABLED && cir.getReturnValue() != null) TreeRelease.compiled(animHandler.oldAnimLines);
    }
}
