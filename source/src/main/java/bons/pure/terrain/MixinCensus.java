package bons.pure.terrain;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * Whose code did Mixin merge into a class (since 1.1.4)? A switch that leaves work out because it knows what a method does must know everybody who changed the method. Mixin
 * marks every member it merges with the mixin it came from (@MixinMerged, kept at run time); this class reads those marks.
 *
 * <p>Known are our own mixins, the ones the caller names (read, and held to their bytes by the caller's guard rows) and accessor-only interfaces: every method an @Accessor or
 * @Invoker, no field and no other Mixin annotation, read from the class file. Those only add methods that read, write or call what is there and change no existing code.
 * Anything else is unknown, and the caller keeps the original. A class whose members cannot be listed counts as changed by somebody unknown as well: a mixin merged a method
 * with a type that is not there (NoClassDefFoundError), or with one that belongs to the other side (NeoForge's RuntimeDistCleaner throws a plain RuntimeException). So does a mixin
 * whose class file cannot be read.
 */
public final class MixinCensus {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;", SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;", INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    /** Injectors that see no more of a method than its arguments and its result; @Inject is another one at these places. */
    private static final Set<String> OUTSIDE = Set.of("Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;", "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;");
    private static final Set<String> ENDS = Set.of("HEAD", "RETURN", "TAIL");
    /** Annotation packages that never make Mixin change code (nullness and documentation markers). */
    private static final String[] INERT = {"Lorg/jetbrains/annotations/", "Ljavax/annotation/", "Lorg/jspecify/annotations/", "Ljava/lang/"};
    private static final String OURS = "bons.furious.mixin.", UNREADABLE = "a mixin that cannot be read";

    private MixinCensus() {
    }

    /** The class's merged methods, each with the mixin it came from; null: the class has members that cannot be listed. */
    private static Map<Method, String> all(Class<?> type) {
        try {
            Map<Method, String> out = new LinkedHashMap<>();
            for (Method m : type.getDeclaredMethods()) {
                MixinMerged merged = m.getAnnotation(MixinMerged.class);
                if (merged != null) out.put(m, merged.mixin());
            }
            return out;
        } catch (LinkageError | RuntimeException e) {
            return null;
        }
    }

    /** The mixins whose methods were merged into the class. Throws where that cannot be read. */
    public static Set<String> merged(Class<?> type) {
        Map<Method, String> all = all(type);
        if (all == null) throw new IllegalStateException(type.getName() + ": " + UNREADABLE);
        return new TreeSet<>(all.values());
    }

    /** The first mixin merged into the class that nobody has read, or null. */
    public static String unknown(Class<?> type, Set<String> known) {
        return first(type, known, b -> !accessorOnly(b));
    }

    /**
     * For a class that dozens of mods change: the first unread mixin that changes a method with one of these names (the running game's, and the ones a mod's source can use), or null.
     * {@code inside}: those that see no more of the method than its arguments and its result do not count.
     */
    public static String unknownAt(Class<?> type, Set<String> known, boolean inside, String... names) {
        Set<String> n = Set.of(names);
        return first(type, known, b -> touches(b, inside, n));
    }

    private static String first(Class<?> type, Set<String> known, Predicate<byte[]> counts) {
        Map<Method, String> all = all(type);
        if (all == null) return UNREADABLE;
        for (String mixin : new TreeSet<>(all.values())) {
            if (mixin.startsWith(OURS) || known.contains(mixin)) continue;
            if (counts(bytes(type.getClassLoader(), mixin), counts)) return mixin;
        }
        return null;
    }

    private static boolean counts(byte[] mixin, Predicate<byte[]> counts) {
        try {
            return mixin == null || counts.test(mixin);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /**
     * For a class that dozens of mods change: the first unread mixin that merged a method taking a parameter of the given type (an injection into a method starts with that method's
     * own parameters, a replacement for one of its calls has that call's), or null.
     */
    public static String unknownTaking(Class<?> type, Class<?> parameter) {
        Map<Method, String> all = all(type);
        if (all == null) return UNREADABLE;
        for (Map.Entry<Method, String> e : all.entrySet()) {
            if (e.getValue().startsWith(OURS)) continue;
            for (Class<?> p : e.getKey().getParameterTypes()) if (p == parameter && counts(bytes(type.getClassLoader(), e.getValue()), b -> !accessorOnly(b))) return e.getValue();
        }
        return null;
    }

    /** The class file as its mod or the game ships it, or null. */
    public static byte[] file(Class<?> type) {
        return bytes(type.getClassLoader(), type.getName());
    }

    private static byte[] bytes(ClassLoader loader, String name) {
        String resource = name.replace('.', '/') + ".class";
        try (InputStream in = (loader != null ? loader : ClassLoader.getSystemClassLoader()).getResourceAsStream(resource)) {
            return in == null ? null : in.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }

    private static ClassNode read(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    static boolean accessorOnly(byte[] bytes) {
        ClassNode node = read(bytes);
        if ((node.access & Opcodes.ACC_INTERFACE) == 0 || node.fields != null && !node.fields.isEmpty()) return false;
        boolean mixin = false;
        for (AnnotationNode a : both(node.visibleAnnotations, node.invisibleAnnotations)) {
            if (a.desc.equals(MIXIN)) mixin = true;
            else if (!inert(a.desc)) return false;
        }
        if (!mixin || node.methods == null || node.methods.isEmpty()) return false;
        for (MethodNode m : node.methods) {
            int gen = 0;
            for (AnnotationNode a : both(m.visibleAnnotations, m.invisibleAnnotations)) {
                if (a.desc.equals(ACCESSOR) || a.desc.equals(INVOKER)) gen++;
                else if (!inert(a.desc)) return false;
            }
            if (gen != 1) return false;
        }
        return true;
    }

    /** This mixin changes a method with one of these names: it has one itself (an overwrite), or an injector names one. */
    static boolean touches(byte[] bytes, boolean inside, Set<String> names) {
        for (MethodNode m : read(bytes).methods) {
            boolean replaces = names.contains(m.name);
            for (AnnotationNode a : both(m.visibleAnnotations, m.invisibleAnnotations)) {
                if (a.desc.equals(SHADOW)) replaces = false;
                if (inside && outside(a)) continue;
                if (value(a, "method") instanceof List<?> l) for (Object s : l) if (!(s instanceof String n) || selects(n, names)) return true;
                if (value(a, "target") instanceof List<?> l) for (Object d : l) if (!(d instanceof AnnotationNode n) || !(value(n, "value") instanceof String s) || selects(s, names)) return true;
            }
            if (replaces) return true;
        }
        return false;
    }

    private static boolean outside(AnnotationNode a) {
        if (OUTSIDE.contains(a.desc)) return true;
        if (!a.desc.equals(INJECT) || !(value(a, "at") instanceof List<?> places)) return false;
        for (Object p : places) if (!(p instanceof AnnotationNode at) || !ENDS.contains(value(at, "value")) || value(at, "shift") != null || value(at, "by") != null) return false;
        return true;
    }

    /** Can this selector mean a member with one of these names? What an injector's "method" can say: name, name(arguments)result, Lowner;name(...), each with "how many" behind the name. A pattern, or a handler of another mixin, may be any. */
    public static boolean selects(String selector, Set<String> names) {
        String s = selector.replaceAll("\\s", "");
        if (s.startsWith("@") || s.startsWith("/") || s.contains("=/")) return true;
        int end = s.indexOf('(');
        if (end >= 0) s = s.substring(0, end);
        s = s.substring(Math.max(s.lastIndexOf(';'), s.lastIndexOf('.')) + 1);
        end = 0;
        while (end < s.length() && (Character.isJavaIdentifierPart(s.charAt(end)) || s.charAt(end) == '<' || s.charAt(end) == '>')) end++;
        return end == 0 || names.contains(s.substring(0, end));
    }

    private static Object value(AnnotationNode a, String name) {
        for (int i = 0; a.values != null && i + 1 < a.values.size(); i += 2) if (name.equals(a.values.get(i))) return a.values.get(i + 1);
        return null;
    }

    private static List<AnnotationNode> both(List<AnnotationNode> a, List<AnnotationNode> b) {
        List<AnnotationNode> out = new ArrayList<>();
        if (a != null) out.addAll(a);
        if (b != null) out.addAll(b);
        return out;
    }

    private static boolean inert(String desc) {
        for (String p : INERT) if (desc.startsWith(p)) return true;
        return false;
    }
}
