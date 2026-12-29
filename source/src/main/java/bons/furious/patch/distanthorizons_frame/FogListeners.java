package bons.furious.patch.distanthorizons_frame;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.bus.ConsumerEventHandler;
import net.neoforged.bus.EventBus;
import net.neoforged.bus.ListenerList;
import net.neoforged.bus.SubscribeEventListener;
import net.neoforged.bus.api.EventListener;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Part of Bons and Furious switch distanthorizons_fog_color_once: who listens to one event on NeoForge.EVENT_BUS (event bus 8.0.5)?
 *
 * The bus keeps a ListenerList per event class. Its array is the one the next post walks, and a new array is made whenever a listener comes or goes. For an
 * event that cannot be cancelled the array holds the generated callers of the @SubscribeEvent methods, and nothing in such a caller tells the method's class.
 * The bus's own table of everybody who registered does: a SubscribeEventListener keeps the caller it made, and the table has it under the object or class
 * whose method it is. A listener given to addListener is named after the class its lambda was written in.
 *
 * All of it is read through reflection. A listener that is not found this way keeps the name of its generated class, which is no name the switch knows.
 */
final class FogListeners {
    private final EventBus bus;
    private final ListenerList list;
    private final Field table, caller, consumer;

    private FogListeners(EventBus bus, ListenerList list, Field table, Field caller, Field consumer) {
        this.bus = bus;
        this.list = list;
        this.table = table;
        this.caller = caller;
        this.consumer = consumer;
    }

    static FogListeners of(Class<?> event) throws ReflectiveOperationException {
        if (!(NeoForge.EVENT_BUS instanceof EventBus bus)) throw new IllegalStateException("the NeoForge bus is a " + NeoForge.EVENT_BUS.getClass().getName());
        Method get = EventBus.class.getDeclaredMethod("getListenerList", Class.class);
        get.setAccessible(true);
        return new FogListeners(bus, (ListenerList) get.invoke(bus, event), open(EventBus.class, "listeners"), open(SubscribeEventListener.class, "handler"), open(ConsumerEventHandler.class, "consumer"));
    }

    private static Field open(Class<?> type, String name) throws ReflectiveOperationException {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    /** The listeners the next post calls; another array after every change. */
    EventListener[] array() {
        return this.list.getListeners();
    }

    /** "class.method" for a @SubscribeEvent method, "lambda in class" for a lambda or method reference, else the name of the listener's class. */
    List<String> names(EventListener[] listeners) throws ReflectiveOperationException {
        Map<EventListener, String> methods = this.methods(listeners);
        List<String> out = new ArrayList<>(listeners.length);
        for (EventListener l : listeners) {
            String name = methods.get(l);
            out.add(name != null ? name : this.other(l));
        }
        return out;
    }

    private Map<EventListener, String> methods(EventListener[] listeners) throws ReflectiveOperationException {
        Set<EventListener> wanted = Collections.newSetFromMap(new IdentityHashMap<>());
        wanted.addAll(Arrays.asList(listeners));
        Map<EventListener, String> out = new IdentityHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) this.table.get(this.bus)).entrySet()) {
            for (Object o : ((List<?>) e.getValue()).toArray()) {                       // a synchronized list: toArray takes its lock
                if (!(o instanceof SubscribeEventListener s)) continue;
                EventListener called = (EventListener) this.caller.get(s);
                if (wanted.contains(called)) out.put(called, name(e.getKey(), s));
                if (wanted.contains(s)) out.put(s, name(e.getKey(), s));
            }
        }
        return out;
    }

    /** The bus registers the methods a class declares itself, so the class of the object under which a listener stands is the method's class. */
    private static String name(Object target, SubscribeEventListener s) {
        Class<?> type = target instanceof Class<?> c ? c : target instanceof Method m ? m.getDeclaringClass() : target.getClass();
        String text = s.toString();                                                    // "@SubscribeEvent: <target> <method><descriptor>"
        int from = text.lastIndexOf(' ') + 1, to = text.indexOf('(', from);
        return type.getName() + "." + (to < 0 ? text : text.substring(from, to));
    }

    private String other(EventListener l) throws ReflectiveOperationException {
        if (l instanceof ConsumerEventHandler) {
            Class<?> type = this.consumer.get(l).getClass();
            return type.isHidden() ? "lambda in " + type.getNestHost().getName() : type.getName();
        }
        return l == null ? "an empty listener" : l.getClass().getName();
    }
}
