package bons.furious.mixin.emf_expression_parser;

import bons.furious.patch.emf_expression_parser.PlainChars;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Iterator;
import java.util.stream.Stream;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import traben.entity_model_features.models.animation.math.expression_tree.MathMethod;

/**
 * emf_plain_char_reader (Entity Model Features 3.2.4, client only): MathMethod.getArgsList splits the arguments of a method
 * through PlainChars instead of a character stream. Why the result is identical: see PlainChars. EMF is LGPL-3.0; no EMF
 * code is carried.
 */
@Mixin(value = MathMethod.class, remap = false)
public abstract class PlainArgumentCharsMixin {
    @WrapOperation(method = "getArgsList", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;iterator()Ljava/util/Iterator;"))
    private static Iterator<Character> bons$plainChars(Stream<Character> chars, Operation<Iterator<Character>> original,
                                                       @Local(argsOnly = true) String args) {
        return PlainChars.read(args, chars, original);
    }
}
