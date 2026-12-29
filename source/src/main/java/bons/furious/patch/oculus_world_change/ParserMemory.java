package bons.furious.patch.oculus_world_change;

import io.github.douira.glsl_transformer.ast.transform.ASTParser;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Bons and Furious switch oculus_parser_memory_freed (Iris 1.8.12; client; since 1.1.4).
 * Idea: ours.
 *
 * What Iris does. The parser that rewrites shader sources (glsl-transformer, a jar inside the Iris jar) keeps all it knows about the last
 * 400 sources, every token and every node of the syntax tree, until the game is closed. A source of a large shader pack is up to
 * seven megabytes that way, a world's programs are about 70 sources, and no world finds one of another world's: with a pack that has
 * programs of its own for several worlds, that is about three gigabytes nobody asks for again. Only the variants of one program within
 * a world profit.
 *
 * What the switch does. When the pipeline of a world stands, the parser forgets the sources it has read for it. Nothing is read twice for
 * that, because oculus_shader_text_saved keeps the finished programs. While that switch is off or keeps out of the way, this one does
 * nothing: a program Iris no longer has would have to be parsed again when you come back.
 *
 * Ported to 1.21.1: no logic change. TransformPatcher's transformer, the parser library's cache (400 sources, one tree and all its tokens
 * each) and setParseCacheSizeAndClear are the same code in Iris 1.8.12 with glsl-transformer 2.0.1.
 *
 * -Dbons_and_furious.parserMemory=false switches it off.
 */
public final class ParserMemory {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    public static final String KEY = "oculus_parser_memory_freed";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.parserMemory", "true"));
    public static final AtomicLong FREED = new AtomicLong();
    /** As many sources as the parser keeps by itself. */
    private static final int SOURCES = 400;
    /** TransformPatcher's parser, from the moment that class is ready. */
    public static ASTParser parser;

    private ParserMemory() {}

    /** PipelineManager.preparePipeline, every frame: once after sources were parsed. */
    public static void pipelineStands() {
        if (!ShaderTexts.parsed) return;
        ShaderTexts.parsed = false;
        if (!enabled || parser == null) return;
        parser.setParseCacheSizeAndClear(SOURCES);
        if (FREED.getAndIncrement() == 0) LOGGER.info("Bons and Furious: {} applies", KEY);
    }
}
