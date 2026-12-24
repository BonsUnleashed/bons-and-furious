package bons.furious.mixin.emf_expression_parser;

import bons.furious.patch.emf_expression_parser.PlainChars;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Iterator;
import java.util.stream.Stream;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import traben.entity_model_features.models.animation.math.expression_tree.MathExpressionParser;

/**
 * emf_plain_char_reader (Entity Model Features 3.2.4, client only): the parser's constructor reads its expression through
 * PlainChars instead of a character stream, and readBracketContents cuts a bracket out of the text by index. The field
 * originalExpression is set to the trimmed text the stream was made from before the iterator() call. Why the result is
 * identical: see PlainChars. EMF is LGPL-3.0; no EMF code is carried.
 */
@Mixin(value = MathExpressionParser.class, remap = false)
public abstract class PlainExpressionCharsMixin {
    @Shadow
    @Final
    private String originalExpression;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;iterator()Ljava/util/Iterator;"))
    private Iterator<Character> bons$plainChars(Stream<Character> chars, Operation<Iterator<Character>> original) {
        return PlainChars.read(this.originalExpression, chars, original);
    }

    @WrapMethod(method = "readBracketContents")
    private static String bons$cutBracket(Iterator<Character> chars, Operation<String> original) {
        return PlainChars.bracket(chars, original);
    }
}
