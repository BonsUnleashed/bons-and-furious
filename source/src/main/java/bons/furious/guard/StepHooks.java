package bons.furious.guard;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Since 1.1.5: for a switch that leaves out calls of a class's own methods (its steps). Asked once, when the class is put
 * together (a config plugin's postApply): does a mixin of another mod replace one of the steps, or can one of its injectors
 * aim at one? Then the other mod's change would be left out as well, and the switch has to stand aside.
 *
 * In doubt the answer is yes: a selector that is a pattern or no plain name, an injector whose target is given another way
 * (Desc), a mixin that cannot be read.
 */
public final class StepHooks {
    private StepHooks() {
    }

    /** Why a switch that leaves out these steps (by every name a selector may use) stands aside, or null. KNOWN: the mixins the switch was written for. */
    public static String find(ClassNode target, Set<String> steps, Set<String> known) {
        try {
            Set<String> others = new LinkedHashSet<>();
            for (MethodNode m : target.methods) {
                String mixin = CallSites.mergedBy(m);
                if (mixin == null || known.contains(mixin) || mixin.startsWith("bons.furious.") || mixin.startsWith("bons.pure.")) continue;
                if (steps.contains(m.name)) return mixin + " replaces " + m.name;
                others.add(mixin);
            }
            for (String mixin : others) {
                String step = hooked(Guards.mixinNode(mixin), steps);
                if (step != null) return mixin + " has a hook in " + step;
            }
            return null;
        } catch (Throwable t) {
            return "the other mods' hooks in " + target.name + " could not be read (" + t + ")";
        }
    }

    /** The first target of an injector of the mixin that can be one of the steps, or null. */
    private static String hooked(ClassNode mixin, Set<String> steps) {
        for (MethodNode h : mixin.methods) {
            for (List<AnnotationNode> list : Arrays.asList(h.visibleAnnotations, h.invisibleAnnotations)) {
                if (list == null) continue;
                for (AnnotationNode a : list) {
                    boolean squared = a.desc.contains("mixinsquared");
                    if (!squared && !a.desc.contains("/inject") || a.desc.endsWith("/Surrogate;") || a.desc.endsWith("/Group;")) continue;
                    Object selectors = null;
                    if (a.values != null)
                        for (int i = 0; i + 1 < a.values.size(); i += 2) if ((squared ? "name" : "method").equals(a.values.get(i))) selectors = a.values.get(i + 1);
                    if (selectors == null) return "a target of " + h.name + " that is not given by name";
                    for (Object s : selectors instanceof List<?> l ? l : List.of(selectors)) if (canName(String.valueOf(s), steps)) return String.valueOf(s);
                }
            }
        }
        return null;
    }

    /** True when a Mixin selector ("name", "name(desc)", "Lowner;name(desc)", "owner.name(desc)", with "+" or "{1}" behind it) can name a step; anything else can. */
    private static boolean canName(String selector, Set<String> steps) {
        String s = selector.strip();
        int paren = s.indexOf('(');
        if (paren >= 0) s = s.substring(0, paren);
        if (s.endsWith("+")) s = s.substring(0, s.length() - 1);
        else if (s.endsWith("}") && s.indexOf('{') > 0) s = s.substring(0, s.indexOf('{'));
        s = s.substring(Math.max(s.lastIndexOf(';'), s.lastIndexOf('.')) + 1);
        if (s.isEmpty()) return true;
        for (int i = 0; i < s.length(); i++) if (!Character.isJavaIdentifierPart(s.charAt(i)) && s.charAt(i) != '<' && s.charAt(i) != '>') return true;
        return steps.contains(s);
    }
}
