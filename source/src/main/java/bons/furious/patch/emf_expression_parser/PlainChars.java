package bons.furious.patch.emf_expression_parser;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Stream;
import org.slf4j.Logger;

/**
 * Bons and Furious switch emf_plain_char_reader (Entity Model Features 3.3.9, client; since 1.1.3). No EMF code here.
 *
 * What EMF does. For every animation expression, and again for every bracket and every method argument inside it,
 * MathExpressionParser's constructor and MathMethod.getArgsList read the text through
 * {@code text.chars().mapToObj(c -> (char) c).iterator()}: a stream pipeline with a spliterator, a buffer and three nested
 * calls per character. MathExpressionParser.readBracketContents pulls the text of a bracket out of that iterator character
 * by character into a StringBuilder.
 *
 * What the switch does. The one iterator() call of each method gives a PlainChars over the same String instead: the same
 * characters, as the same Character objects (Character.valueOf in both), in the same order, hasNext() true exactly as long,
 * NoSuchElementException after the end. A String never changes, so reading it later or earlier makes no difference. The
 * stream object EMF built is simply never run (a stream does nothing before its terminal operation). readBracketContents
 * finds the closing bracket by index and cuts the text out of the String when it gets a PlainChars; every other iterator
 * goes to EMF's own loop.
 *
 * Ported to 1.21.1: these four methods are the same in EMF 3.3.9.
 *
 * -Dbons_and_furious.emfPlainCharReader=false switches it off at run time.
 * -Dbons_and_furious.emfPlainCharReader.verify=true (verification runs): every text is also read through EMF's stream and
 * every bracket also cut by EMF's loop; differences are logged and counted, a summary is printed at exit.
 */
public final class PlainChars implements Iterator<Character> {
    static final String KEY = "emf_plain_char_reader";
    private static final Logger LOGGER = LogUtils.getLogger();
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.emfPlainCharReader", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.emfPlainCharReader.verify");
    public static final LongAdder TEXTS = new LongAdder(), BRACKETS = new LongAdder(), DIFFERENCES = new LongAdder();
    private static volatile boolean announced;

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": texts read twice "
                    + TEXTS.sum() + ", brackets cut twice " + BRACKETS.sum() + ", differences " + DIFFERENCES.sum())));
        }
    }

    private final String text;
    private int next;

    public PlainChars(String text) {
        this.text = text;
    }

    /** The {@code Stream.iterator()} call of EMF's two readers; {@code chars} is {@code text.chars().mapToObj(...)}. */
    public static Iterator<Character> read(String text, Stream<Character> chars, Operation<Iterator<Character>> original) {
        if (!enabled || text == null) return original.call(chars);
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} reads EMF's animation expressions without character streams{}", KEY, VERIFY ? " - verification on" : "");
        }
        if (VERIFY) {
            TEXTS.increment();
            PlainChars mine = new PlainChars(text);
            Iterator<Character> theirs = original.call(chars);
            boolean same = true;
            while (same && theirs.hasNext()) same = mine.hasNext() && theirs.next().charValue() == mine.next().charValue();
            if (!same || mine.hasNext()) difference("the characters of \"" + text + "\"");
        }
        return new PlainChars(text);
    }

    /** MathExpressionParser.readBracketContents: the text up to the bracket that closes the open one, which is consumed. */
    public static String bracket(Iterator<Character> chars, Operation<String> original) {
        if (!(chars instanceof PlainChars)) return original.call(chars);
        PlainChars plain = (PlainChars) chars;
        if (!VERIFY) return plain.cutBracket();
        PlainChars twin = new PlainChars(plain.text);
        twin.next = plain.next;
        String theirs = original.call(twin), mine = plain.cutBracket();
        BRACKETS.increment();
        if (!theirs.equals(mine) || twin.next != plain.next) difference("the bracket \"" + theirs + "\" against \"" + mine + "\"");
        return mine;
    }

    @Override
    public boolean hasNext() {
        return this.next < this.text.length();
    }

    @Override
    public Character next() {
        int i = this.next;
        if (i >= this.text.length()) throw new NoSuchElementException();
        this.next = i + 1;
        return this.text.charAt(i);
    }

    /**
     * The characters from here to the ')' that is not opened here, without it, and everything when there is none; the
     * reading position ends behind that ')' or at the end of the text.
     */
    String cutBracket() {
        String s = this.text;
        int start = this.next, length = s.length(), depth = 0;
        for (int i = start; i < length; i++) {
            char c = s.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')' && depth-- == 0) {
                this.next = i + 1;
                return s.substring(start, i);
            }
        }
        this.next = length;
        return s.substring(start);
    }

    private static void difference(String what) {
        DIFFERENCES.increment();
        if (DIFFERENCES.sum() <= 20) LOGGER.warn("Bons and Furious: {} read {} differently", KEY, what);
    }
}
