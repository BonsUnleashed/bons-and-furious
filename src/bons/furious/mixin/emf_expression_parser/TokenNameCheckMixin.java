package bons.furious.mixin.emf_expression_parser;

import bons.furious.patch.emf_expression_parser.VariableNames;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser;

/**
 * emf_variable_name_checks (Entity Model Features 3.2.4, client only): the parser's test for a variable name that starts
 * with a digit or '_' runs without a regular expression. The Float.parseFloat call of the same method belongs to
 * emf_token_number_precheck and is not touched. Why the answer is identical: see VariableNames. EMF is LGPL-3.0; no EMF code
 * is carried.
 */
@Mixin(value = MathExpressionParser.class, remap = false)
public abstract class TokenNameCheckMixin {
    @WrapOperation(method = "readVariableOrConstant", at = @At(value = "INVOKE", target = "Ljava/lang/String;matches(Ljava/lang/String;)Z"))
    private boolean bons$plainCheck(String name, String pattern, Operation<Boolean> original) {
        return VariableNames.matches(name, pattern, original);
    }
}
