package bons.furious.patch.emf_tree_release;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;

/**
 * Bons and Furious switch emf_expression_tree_release (Entity Model Features 3.2.4, client).
 *
 * EMF reads every animation line of a model into a tree of objects, compiles all lines of the model to one method and from
 * then on runs only that method. The trees stay in memory, because the compiled animation keeps the handler they hang on for
 * the text of a possible error message. That text is made from the model's name, not from the trees.
 *
 * Once a model's animation has been compiled, the table of its trees is emptied. Only the compiler and the interpreter read
 * it, and the interpreter runs only for models that were not compiled (compiled maths off in EMF's settings), which keep it.
 * Runtime flag -Dbons_and_furious.emfExpressionTreeRelease=false. EMF is LGPL-3.0; none of its code is carried.
 */
public final class TreeRelease {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.emfExpressionTreeRelease", "true"));
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicInteger MODELS = new AtomicInteger();

    private TreeRelease() {}

    public static void compiled(Map<?, ?> trees) {
        trees.clear();
        if (MODELS.getAndIncrement() == 0) LOGGER.info("Bons and Furious: emf_expression_tree_release drops the animation trees of compiled models");
    }
}
