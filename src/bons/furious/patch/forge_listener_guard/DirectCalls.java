package bons.furious.patch.forge_listener_guard;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraftforge.eventbus.ASMEventHandler;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventListener;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * forge_event_direct_calls: one listener array of the Forge bus written out as code (since 1.1.4).
 *
 * {@link #make} generates a hidden class for one array: a constant per listener and one call after the other, in array
 * order, where eventbus 6.2.33 walks the array and makes two interface calls per listener (the ASMEventHandler, then its
 * generated wrapper). The machine code compiler then knows every callee and can place the listener's own opening test
 * right there.
 *
 * What the code does per listener, exactly as EventBus.post's loop and ASMEventHandler.invoke do it:
 *  - an ASMEventHandler: its two tests ("not cancelled, or the listener wants cancelled events" and "no generic filter, or
 *    the event's generic type is the filter"), then its wrapper's invoke. receiveCanceled is read once from the
 *    annotation, whose values never change; handler, annotation and filter are final fields of the handler;
 *  - the handler class eventbus uses for events that cannot be cancelled: its wrapper's invoke;
 *  - every other listener (lambdas, phase markers, handlers of other makes): its own invoke;
 *  - a phase marker when the bus does not track phases: nothing.
 * A throwable from any listener goes to the bus's exception handler with this post's array and the listener's index, and
 * is thrown on, as in EventBus.post. The calls are split into methods of {@link #PART} listeners, so a change the machine
 * code compiler has to take back concerns one part and not all of them.
 */
abstract class DirectCalls {
    static final int PART = 8;
    private static final String ME = Type.getInternalName(DirectCalls.class), GEN = ME + "$Array", LISTENER = Type.getInternalName(IEventListener.class),
            EVENT = Type.getInternalName(Event.class), GENERIC = "net/minecraftforge/eventbus/api/IGenericEvent", BUS = Type.getInternalName(BusInternals.class),
            TYPE = "java/lang/reflect/Type", RUN = "(L" + EVENT + ";[L" + LISTENER + ";[J)V";
    final BusInternals bi;
    /** verification runs only: the plan this code was written from */
    Plan plan;

    DirectCalls(BusInternals bi) {
        this.bi = bi;
    }

    /**
     * Calls every listener of `listeners` (the array this code was made from) on the event. skip: bit i set = listener i's
     * early return is proven for this event (GuardTable); null when no listener of the array has such a test.
     */
    abstract void run(Event event, IEventListener[] listeners, long[] skip);

    /** EventBus.post's catch block: tell the bus's exception handler, then throw on. */
    final RuntimeException failed(Event event, IEventListener[] listeners, int index, Throwable t) {
        bi.handler.handleException(bi.bus, event, listeners, index, t);
        throw DirectCalls.<RuntimeException>sneaky(t);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneaky(Throwable t) throws T {
        throw (T) t;
    }

    /** What is written for each listener of one array. */
    static final class Plan {
        /** the object whose invoke is called (null = nothing is called) */
        final IEventListener[] call;
        /** ASMEventHandler's tests: not for a cancelled event; only for events of this generic type (null = no filter) */
        final boolean[] notCancelled;
        final java.lang.reflect.Type[] filter;

        Plan(IEventListener[] listeners, boolean trackPhases) {
            int n = listeners.length;
            call = new IEventListener[n];
            notCancelled = new boolean[n];
            filter = new java.lang.reflect.Type[n];
            for (int i = 0; i < n; i++) {
                IEventListener l = listeners[i];
                if (l.getClass() == EventPriority.class) {
                    call[i] = trackPhases ? l : null;
                    continue;
                }
                call[i] = l;
                if (!(l instanceof ASMEventHandler h)) continue;
                boolean plain = ListenerTargets.nonCancelable(h);
                if (!plain && l.getClass() != ASMEventHandler.class) continue;
                IEventListener wrapper = ListenerTargets.wrapper(h);
                if (wrapper == null) continue;
                if (!plain) {
                    net.minecraftforge.eventbus.api.SubscribeEvent sub = ListenerTargets.annotation(h);
                    if (sub == null) continue;
                    notCancelled[i] = !sub.receiveCanceled();
                    filter[i] = ListenerTargets.filter(h);
                }
                call[i] = wrapper;
            }
        }

        /** True when both plans call the same objects under the same tests. */
        boolean same(Plan o) {
            if (o.call.length != call.length) return false;
            for (int i = 0; i < call.length; i++) if (call[i] != o.call[i] || notCancelled[i] != o.notCancelled[i] || filter[i] != o.filter[i]) return false;
            return true;
        }
    }

    /** The code for this array. tested[i] = listener i has an early-return test (its bit of `skip` is read); null = none has. */
    static DirectCalls make(BusInternals bi, IEventListener[] listeners, boolean[] tested, boolean keepPlan) throws Throwable {
        Plan plan = new Plan(listeners, bi.trackPhases);
        MethodHandles.Lookup hidden = MethodHandles.lookup().defineHiddenClassWithClassData(bytes(plan, tested), new Object[] {plan.call, plan.filter}, true);
        DirectCalls made = (DirectCalls) hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class, BusInternals.class)).invoke(bi);
        if (keepPlan) made.plan = plan;
        return made;
    }

    private static byte[] bytes(Plan plan, boolean[] tested) {
        int n = plan.call.length;
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String a, String b) {
                return "java/lang/Object";
            }
        };
        w.visit(Opcodes.V17, Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_SYNTHETIC, GEN, null, ME, null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        m.visitCode();
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "lookup", "()Ljava/lang/invoke/MethodHandles$Lookup;", false);
        m.visitLdcInsn("_");
        m.visitLdcInsn(Type.getType(Object[].class));
        m.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodHandles", "classData",
                "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;)Ljava/lang/Object;", false);
        m.visitTypeInsn(Opcodes.CHECKCAST, "[Ljava/lang/Object;");
        m.visitVarInsn(Opcodes.ASTORE, 0);
        constants(w, m, "c", LISTENER, 0, plan.call);
        constants(w, m, "f", TYPE, 1, plan.filter);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        m = w.visitMethod(0, "<init>", "(L" + BUS + ";)V", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, ME, "<init>", "(L" + BUS + ";)V", false);
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        m = w.visitMethod(0, "run", RUN, null, null);
        m.visitCode();
        for (int p = 0; p * PART < n; p++) {
            for (int v = 0; v < 4; v++) m.visitVarInsn(Opcodes.ALOAD, v);
            m.visitMethodInsn(Opcodes.INVOKESPECIAL, GEN, "part" + p, RUN, false);
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        for (int p = 0; p * PART < n; p++) part(w, plan, tested, p);
        w.visitEnd();
        return w.toByteArray();
    }

    /** One static final field per object of data[slot], set from the class data. */
    private static void constants(ClassWriter w, MethodVisitor m, String prefix, String type, int slot, Object[] values) {
        m.visitVarInsn(Opcodes.ALOAD, 0);
        push(m, slot);
        m.visitInsn(Opcodes.AALOAD);
        m.visitTypeInsn(Opcodes.CHECKCAST, "[L" + type + ";");
        m.visitVarInsn(Opcodes.ASTORE, 1);
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) continue;
            w.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, prefix + i, "L" + type + ";", null, null).visitEnd();
            m.visitVarInsn(Opcodes.ALOAD, 1);
            push(m, i);
            m.visitInsn(Opcodes.AALOAD);
            m.visitFieldInsn(Opcodes.PUTSTATIC, GEN, prefix + i, "L" + type + ";");
        }
    }

    /** private void part<p>(Event event, IEventListener[] listeners, long[] skip): listeners p * PART .. p * PART + PART - 1. */
    private static void part(ClassWriter w, Plan plan, boolean[] tested, int p) {
        int from = p * PART, to = Math.min(plan.call.length, from + PART);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, "part" + p, RUN, null, null);
        m.visitCode();
        Label begin = new Label(), end = new Label(), thrown = new Label();
        m.visitTryCatchBlock(begin, end, thrown, null);
        boolean bits = false;
        for (int i = from; i < to; i++) bits |= tested != null && tested[i] && plan.call[i] != null;
        if (bits) {
            m.visitVarInsn(Opcodes.ALOAD, 3);
            push(m, from >>> 6);
            m.visitInsn(Opcodes.LALOAD);
            m.visitVarInsn(Opcodes.LSTORE, 5);
        }
        push(m, from);
        m.visitVarInsn(Opcodes.ISTORE, 4);
        m.visitLabel(begin);
        for (int i = from; i < to; i++) {
            if (plan.call[i] == null) continue;
            Label next = new Label();
            push(m, i);
            m.visitVarInsn(Opcodes.ISTORE, 4);
            if (tested != null && tested[i]) {
                m.visitVarInsn(Opcodes.LLOAD, 5);
                m.visitLdcInsn(1L << i);
                m.visitInsn(Opcodes.LAND);
                m.visitInsn(Opcodes.LCONST_0);
                m.visitInsn(Opcodes.LCMP);
                m.visitJumpInsn(Opcodes.IFNE, next);
            }
            if (plan.notCancelled[i]) {
                m.visitVarInsn(Opcodes.ALOAD, 1);
                m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, EVENT, "isCanceled", "()Z", false);
                m.visitJumpInsn(Opcodes.IFNE, next);
            }
            if (plan.filter[i] != null) {
                m.visitFieldInsn(Opcodes.GETSTATIC, GEN, "f" + i, "L" + TYPE + ";");
                m.visitVarInsn(Opcodes.ALOAD, 1);
                m.visitTypeInsn(Opcodes.CHECKCAST, GENERIC);
                m.visitMethodInsn(Opcodes.INVOKEINTERFACE, GENERIC, "getGenericType", "()L" + TYPE + ";", true);
                m.visitJumpInsn(Opcodes.IF_ACMPNE, next);
            }
            m.visitFieldInsn(Opcodes.GETSTATIC, GEN, "c" + i, "L" + LISTENER + ";");
            m.visitVarInsn(Opcodes.ALOAD, 1);
            m.visitMethodInsn(Opcodes.INVOKEINTERFACE, LISTENER, "invoke", "(L" + EVENT + ";)V", true);
            m.visitLabel(next);
        }
        m.visitInsn(Opcodes.NOP);
        m.visitLabel(end);
        m.visitInsn(Opcodes.RETURN);
        m.visitLabel(thrown);
        m.visitVarInsn(Opcodes.ASTORE, 7);
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitVarInsn(Opcodes.ALOAD, 1);
        m.visitVarInsn(Opcodes.ALOAD, 2);
        m.visitVarInsn(Opcodes.ILOAD, 4);
        m.visitVarInsn(Opcodes.ALOAD, 7);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, ME, "failed", "(L" + EVENT + ";[L" + LISTENER + ";ILjava/lang/Throwable;)Ljava/lang/RuntimeException;", false);
        m.visitInsn(Opcodes.ATHROW);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    private static void push(MethodVisitor m, int v) {
        if (v >= -1 && v <= 5) m.visitInsn(Opcodes.ICONST_0 + v);
        else if (v >= Byte.MIN_VALUE && v <= Byte.MAX_VALUE) m.visitIntInsn(Opcodes.BIPUSH, v);
        else m.visitIntInsn(Opcodes.SIPUSH, v);
    }
}