package bons.furious.patch.distanthorizons_frame;

import bons.pure.terrain.MixinCensus;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Does a dimension answer the same whenever it is asked for the fog colour of one biome colour and brightness (DimensionSpecialEffects.getBrightnessDependentFogColor)?
 * FogRenderer.setupColor asks it for the biomes around the camera, and in a mod's dimension that is the mod's own code.
 *
 * Read from the class file, once per class. The method may use its arguments, numbers, arithmetic, final fields, Vec3's methods between vectors and numbers, Math without random,
 * Mth's number methods, and methods of the same kind that nobody can override. Anything else (a field that moves, the clock, a counter, an object whose contents move, another
 * mod's change to the class or to one below the method's) counts as "may differ", and {@link FogColorOnce} then makes every call in that dimension, as without the switch.
 */
final class DimensionFog {
    private static final String NAME = "getBrightnessDependentFogColor", DESCRIPTOR = "(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;";
    private static final String VEC3 = "net/minecraft/world/phys/Vec3", VECTOR = "L" + VEC3 + ";", MTH = "net/minecraft/util/Mth";
    private static final int DEPTH = 4;
    private static final ClassValue<Boolean> STEADY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            boolean steady;
            try {
                steady = steady(type, NAME, DESCRIPTOR, 0);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                steady = false;
            }
            if (!steady) LogManager.getLogger("Bons and Furious").info("Bons and Furious: {} makes every call in this dimension: {} may give another fog colour each time", FogColorOnce.KEY, type.getName());
            return steady;
        }
    };

    private DimensionFog() {}

    static boolean steady(Class<?> effects) {
        return STEADY.get(effects);
    }

    private static boolean steady(Class<?> type, String name, String descriptor, int depth) throws ReflectiveOperationException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (MixinCensus.unknown(c, Set.of()) != null) return false;                 // it may have changed the method, or given this class one of its own
            ClassNode file = file(c);
            if (file == null) return false;
            for (MethodNode m : file.methods) if (m.name.equals(name) && m.desc.equals(descriptor)) return body(c, m, depth);
        }
        return false;
    }

    private static boolean body(Class<?> c, MethodNode m, int depth) throws ReflectiveOperationException {
        if (m.instructions.size() == 0) return false;            // abstract or native
        for (AbstractInsnNode i : m.instructions) {
            int op = i.getOpcode();
            boolean fine = switch (i.getType()) {
                case AbstractInsnNode.LABEL, AbstractInsnNode.LINE, AbstractInsnNode.FRAME, AbstractInsnNode.JUMP_INSN, AbstractInsnNode.VAR_INSN, AbstractInsnNode.IINC_INSN,
                        AbstractInsnNode.TABLESWITCH_INSN, AbstractInsnNode.LOOKUPSWITCH_INSN -> true;
                case AbstractInsnNode.INT_INSN -> op != Opcodes.NEWARRAY;
                case AbstractInsnNode.INSN -> !(op >= Opcodes.IALOAD && op <= Opcodes.SALOAD || op >= Opcodes.IASTORE && op <= Opcodes.SASTORE || op == Opcodes.ARRAYLENGTH || op == Opcodes.ATHROW
                        || op == Opcodes.MONITORENTER || op == Opcodes.MONITOREXIT);
                case AbstractInsnNode.LDC_INSN -> ((LdcInsnNode) i).cst instanceof Number;
                case AbstractInsnNode.TYPE_INSN -> op == Opcodes.NEW && ((TypeInsnNode) i).desc.equals(VEC3);
                case AbstractInsnNode.FIELD_INSN -> (op == Opcodes.GETFIELD || op == Opcodes.GETSTATIC) && stays(c, (FieldInsnNode) i);
                case AbstractInsnNode.METHOD_INSN -> call(c, (MethodInsnNode) i, depth);
                default -> false;
            };
            if (!fine) return false;
        }
        return true;
    }

    /** A final field: what is in it never changes (what an object in it holds is asked field by field, method by method). */
    private static boolean stays(Class<?> c, FieldInsnNode f) throws ReflectiveOperationException {
        for (Class<?> o = owner(c, f.owner); o != null; o = o.getSuperclass()) {
            ClassNode file = file(o);
            if (file == null) return false;
            for (FieldNode n : file.fields) if (n.name.equals(f.name) && n.desc.equals(f.desc)) return (n.access & Opcodes.ACC_FINAL) != 0;
        }
        return false;
    }

    private static boolean call(Class<?> c, MethodInsnNode m, int depth) throws ReflectiveOperationException {
        if (m.owner.equals(VEC3)) return numbers(m.desc.replace(VECTOR, ""));          // not its random offset, nor what is read from a vector that can be moved
        if (m.owner.equals("java/lang/Math") || m.owner.equals("java/lang/StrictMath")) return !m.name.equals("random");
        if (m.owner.equals(MTH)) return numbers(m.desc);
        if (depth == DEPTH || m.owner.startsWith("java/") || m.owner.startsWith("[") || m.getOpcode() == Opcodes.INVOKEINTERFACE) return false;
        Class<?> owner = owner(c, m.owner);
        return (m.getOpcode() != Opcodes.INVOKEVIRTUAL || settled(owner, m)) && steady(owner, m.name, m.desc, depth + 1);
    }

    /** Nothing but numbers go in and come out. */
    private static boolean numbers(String descriptor) {
        return descriptor.indexOf('L') < 0 && descriptor.indexOf('[') < 0;
    }

    /** Nobody can override it: the class or the method is final. */
    private static boolean settled(Class<?> owner, MethodInsnNode m) {
        for (Class<?> c = owner; c != null; c = c.getSuperclass()) {
            ClassNode file = file(c);
            if (file == null) return false;
            for (MethodNode n : file.methods) if (n.name.equals(m.name) && n.desc.equals(m.desc)) return ((file(owner).access | n.access) & Opcodes.ACC_FINAL) != 0 || (n.access & Opcodes.ACC_PRIVATE) != 0;
        }
        return false;
    }

    private static Class<?> owner(Class<?> c, String name) throws ClassNotFoundException {
        return Class.forName(name.replace('/', '.'), false, c.getClassLoader());
    }

    private static ClassNode file(Class<?> c) {
        byte[] b = MixinCensus.file(c);
        if (b == null) return null;
        ClassNode node = new ClassNode();
        new ClassReader(b).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }
}
