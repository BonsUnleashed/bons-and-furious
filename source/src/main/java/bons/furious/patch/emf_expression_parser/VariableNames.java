package bons.furious.patch.emf_expression_parser;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;

/**
 * Bons and Furious switch emf_variable_name_checks (Entity Model Features 3.3.9, client; since 1.1.3). No EMF code here.
 *
 * What EMF does. Every variable in an animation expression is offered to up to four variable factories, and each asks
 * {@code name.matches("<pattern>")}: String.matches compiles the pattern anew at every call. The parser asks a fifth pattern
 * for every token that is not a number. The animation compiler asks the four factories again for each variable it uses.
 *
 * What the switch does. Those five String.matches calls are answered by plain character checks that accept exactly the
 * strings the patterns accept (String.matches needs the whole string to match, so a '$' at the end and a '^' at the start
 * add nothing, and a line terminator at the end is never skipped):
 * <pre>
 *   global_(var|varb)\.\w+                                  "global_var." or "global_varb.", then word characters
 *   (var|varb)\.\w+                                         "var." or "varb.", then word characters
 *   (render)\.\w+                                           "render.", then word characters
 *   [a-zA-Z0-9_]+\.([trs][xyz]$|visible$|visible_boxes$)    word characters, one '.', then one of the 11 endings
 *   ^(\d|_).*                                               a digit or '_', then no line terminator
 * </pre>
 * A word character (\w) and a digit (\d) are ASCII only without Pattern flags, and '.' matches everything but \n, \r,
 * U+0085, U+2028 and U+2029. Any other pattern text (a changed EMF, another mod) goes to String.matches. The checks have no
 * side effects, as String.matches has none.
 *
 * Ported to 1.21.1: the five checks and their patterns are the same in EMF 3.3.9.
 *
 * -Dbons_and_furious.emfVariableNameChecks=false switches it off at run time.
 * -Dbons_and_furious.emfVariableNameChecks.verify=true (verification runs): String.matches answers too; differences are
 * logged and counted, a summary is printed at exit.
 */
public final class VariableNames {
    static final String KEY = "emf_variable_name_checks";
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String GLOBAL = "global_(var|varb)\\.\\w+";
    public static final String ENTITY = "(var|varb)\\.\\w+";
    public static final String RENDER = "(render)\\.\\w+";
    public static final String PART = "[a-zA-Z0-9_]+\\.([trs][xyz]$|visible$|visible_boxes$)";
    public static final String DIGIT_FIRST = "^(\\d|_).*";
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.emfVariableNameChecks", "true"));
    public static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.emfVariableNameChecks.verify");
    public static final LongAdder CHECKS = new LongAdder(), DIFFERENCES = new LongAdder();
    private static volatile boolean announced;

    static {
        if (VERIFY) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious " + KEY + ": names checked twice "
                    + CHECKS.sum() + ", differences " + DIFFERENCES.sum())));
        }
    }

    private VariableNames() {
    }

    /** A {@code name.matches(pattern)} call of EMF's parser and variable factories. */
    public static boolean matches(String name, String pattern, Operation<Boolean> original) {
        if (!enabled || name == null) return original.call(name, pattern);
        boolean mine;
        if (PART.equals(pattern)) mine = isPart(name);
        else if (ENTITY.equals(pattern)) mine = isEntity(name, 0);
        else if (DIGIT_FIRST.equals(pattern)) mine = isDigitFirst(name);
        else if (RENDER.equals(pattern)) mine = name.startsWith("render.") && isWord(name, 7, name.length());
        else if (GLOBAL.equals(pattern)) mine = name.startsWith("global_") && isEntity(name, 7);
        else return original.call(name, pattern);
        if (!announced) {
            announced = true;
            LOGGER.info("Bons and Furious: {} checks EMF's variable names without regular expressions{}", KEY, VERIFY ? " - verification on" : "");
        }
        if (VERIFY) {
            CHECKS.increment();
            boolean theirs = original.call(name, pattern);
            if (theirs != mine) {
                DIFFERENCES.increment();
                if (DIFFERENCES.sum() <= 20) LOGGER.warn("Bons and Furious: {} answered {} for \"{}\" and {}", KEY, mine, name, pattern);
            }
            return theirs;
        }
        return mine;
    }

    /** From {@code at} on: "var." or "varb.", then at least one word character and nothing else. */
    static boolean isEntity(String name, int at) {
        if (!name.startsWith("var", at)) return false;
        int dot = at + 3;
        if (dot < name.length() && name.charAt(dot) == 'b') dot++;
        return dot < name.length() && name.charAt(dot) == '.' && isWord(name, dot + 1, name.length());
    }

    /** Word characters, a '.', then t / r / s with x / y / z, "visible" or "visible_boxes". */
    static boolean isPart(String name) {
        int dot = name.indexOf('.');
        if (dot < 1) return false;
        int rest = name.length() - dot - 1;
        if (rest == 2) {
            char a = name.charAt(dot + 1), b = name.charAt(dot + 2);
            if ((a != 't' && a != 'r' && a != 's') || b < 'x' || b > 'z') return false;
        } else if (rest == 7) {
            if (!name.endsWith("visible")) return false;
        } else if (rest != 13 || !name.endsWith("visible_boxes")) {
            return false;
        }
        return isWord(name, 0, dot);
    }

    /** A digit or '_', then any characters but line terminators. */
    static boolean isDigitFirst(String name) {
        int length = name.length();
        if (length == 0) return false;
        char first = name.charAt(0);
        if (first != '_' && (first < '0' || first > '9')) return false;
        for (int i = 1; i < length; i++) {
            char c = name.charAt(i);
            if (c == '\n' || c == '\r' || c == 0x85 || c == 0x2028 || c == 0x2029) return false;
        }
        return true;
    }

    /** At least one character in [from, to), all of them ASCII letters, digits or '_'. */
    static boolean isWord(String name, int from, int to) {
        if (from >= to) return false;
        for (int i = from; i < to; i++) {
            char c = name.charAt(i);
            if ((c < 'a' || c > 'z') && (c < 'A' || c > 'Z') && (c < '0' || c > '9') && c != '_') return false;
        }
        return true;
    }
}
