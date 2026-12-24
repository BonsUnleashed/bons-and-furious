package bons.furious.mixin.emf_expression_parser;

import bons.furious.patch.emf_expression_parser.VariableNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import traben.entity_model_features.models.animation.math.variables.factories.GlobalVariableFactory;
import traben.entity_model_features.models.animation.math.variables.factories.ModelPartVariableFactory;
import traben.entity_model_features.models.animation.math.variables.factories.ModelVariableFactory;
import traben.entity_model_features.models.animation.math.variables.factories.RenderVariableFactory;

/**
 * emf_variable_name_checks (Entity Model Features 3.2.4, client only): the four variable factories decide "is this my
 * variable" without compiling a regular expression at every question. Why the answers are identical: see VariableNames.
 * EMF is LGPL-3.0; no EMF code is carried.
 */
@Mixin(value = {GlobalVariableFactory.class, ModelPartVariableFactory.class, ModelVariableFactory.class, RenderVariableFactory.class}, remap = false)
public abstract class FactoryNameCheckMixin {
    @WrapOperation(method = "createsThisVariable", at = @At(value = "INVOKE", target = "Ljava/lang/String;matches(Ljava/lang/String;)Z"))
    private boolean bons$plainCheck(String name, String pattern, Operation<Boolean> original) {
        return VariableNames.matches(name, pattern, original);
    }
}
