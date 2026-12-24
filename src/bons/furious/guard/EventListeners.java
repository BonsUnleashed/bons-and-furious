package bons.furious.guard;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.ASMEventHandler;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventListener;

/**
 * Who listens to a Forge event right now, by name (since 1.1.4; eventbus 6.2.x). For switches that leave a repeated post of an
 * event out because they have read what every listener does: an unread one means the original runs. Reads only.
 *
 * Names: an @SubscribeEvent method = its generated wrapper's class name, "<package>.__<Class>_<method>_<Event>"; a listener added
 * as a lambda or method reference = "lambda in <class that contains it>"; anything else = "? <class>". Phase markers are left out.
 */
public final class EventListeners {
    private static final VarHandle HANDLER, LISTENERS;
    private static final int BUS;

    static {
        VarHandle h = null, l = null;
        int id = -1;
        try {
            h = MethodHandles.privateLookupIn(ASMEventHandler.class, MethodHandles.lookup()).findVarHandle(ASMEventHandler.class, "handler", IEventListener.class);
            MethodHandles.Lookup in = MethodHandles.privateLookupIn(EventBus.class, MethodHandles.lookup());
            l = in.findVarHandle(EventBus.class, "listeners", ConcurrentHashMap.class);
            if (MinecraftForge.EVENT_BUS.getClass() == EventBus.class) id = (int) in.findVarHandle(EventBus.class, "busID", int.class).get((EventBus) MinecraftForge.EVENT_BUS);
        } catch (Throwable t) {
            id = -1;
        }
        HANDLER = h;
        LISTENERS = l;
        BUS = HANDLER == null || LISTENERS == null ? -1 : id;
    }

    private EventListeners() {}

    /** The event class's listener list, or null when this bus cannot be read. */
    public static ListenerList list(Class<? extends Event> type) {
        try {
            return BUS < 0 ? null : EventListenerHelper.getListenerList(type);
        } catch (Throwable t) {
            return null;
        }
    }

    /** The array the next post on MinecraftForge.EVENT_BUS walks. eventbus makes a new one whenever a listener comes or goes. */
    public static IEventListener[] array(ListenerList list) {
        return list.getListeners(BUS);
    }

    /** One name per listener (see the class comment), or null when that cannot be told. */
    public static List<String> names(IEventListener[] array) {
        List<String> out = new ArrayList<>();
        try {
            for (IEventListener l : array) {
                if (l.getClass() == EventPriority.class) continue;
                if (l instanceof ASMEventHandler h && (l.getClass() == ASMEventHandler.class || l.getClass().getName().equals("net.minecraftforge.eventbus.ASMEventHandler$1"))) {
                    Object wrapper = HANDLER.get(h);
                    out.add(wrapper == null ? "? no handler" : wrapper.getClass().getName());
                } else {
                    String host = host(l);
                    out.add(host == null ? "? " + l.getClass().getName() : "lambda in " + host);
                }
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** The class whose lambda was given to addListener (the bus keeps the given object as the key of what it registered), or null. */
    private static String host(IEventListener l) {
        for (Map.Entry<?, ?> e : ((ConcurrentHashMap<?, ?>) LISTENERS.get((EventBus) MinecraftForge.EVENT_BUS)).entrySet()) {
            if (!(e.getValue() instanceof List<?> made)) continue;
            synchronized (made) {
                for (Object o : made) {
                    if (o != l) continue;
                    String n = e.getKey().getClass().getName();
                    int cut = n.indexOf("$$Lambda");
                    return cut < 0 ? null : n.substring(0, cut);
                }
            }
        }
        return null;
    }
}
