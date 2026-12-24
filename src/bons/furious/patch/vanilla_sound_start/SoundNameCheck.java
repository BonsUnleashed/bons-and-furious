package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.logging.LogUtils;
import com.sonicether.soundphysics.SoundPhysics;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.client.event.sound.PlayStreamingSourceEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import org.slf4j.Logger;

/**
 * vanilla_sound_start_no_wait, rigs only (.metrics=true with Sound Physics installed): Forge reports every sound on the sound thread right
 * after Channel.play, where Sound Physics has just read its two fields. Counts how often they held that sound's own category and name.
 * Run it with and without the switch: a sound whose file was still loading when it started is played later, after other sounds have written
 * their names, and can miss in both. Those are counted apart; a miss of a sound whose file was ready is the mistake SoundNames prevents.
 *
 * <p>Every start is followed by itself, through the channel it got: one sound object can be started twice, once while its file loads and
 * again when it is there. A miss of a start whose file was ready is written to the log with everything that happened around it.
 */
final class SoundNameCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LongAdder RIGHT = new LongAdder(), WRONG = new LongAdder(), STREAM_RIGHT = new LongAdder(), STREAM_WRONG = new LongAdder();
    private static final LongAdder WRONG_LOADING = new LongAdder(), RIGHT_LOADING = new LongAdder(), UNSEEN = new LongAdder(), TWICE = new LongAdder(), ELSEWHERE = new LongAdder();
    private static final AtomicLong NUMBER = new AtomicLong();
    private static final ThreadLocal<Start> TAKEN = new ThreadLocal<>();
    private static final Map<Channel, EarlyHandleFuture> BY_CHANNEL = new ConcurrentHashMap<>();
    private static final Map<SoundInstance, Start> LAST = new java.util.WeakHashMap<>();
    /** The last things that happened, oldest first. */
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();
    private static final long ZERO = System.nanoTime();
    private static Map<?, ?> buffers;
    private static boolean on;
    private static int logged;
    private static Thread game;

    /** One call of SoundEngine.play that got as far as asking for a channel. */
    record Start(long number, String category, String name, boolean loading, boolean unknown, long before, String thread) {
    }

    private SoundNameCheck() {
    }

    static void start() {
        try {
            Field category = SoundPhysics.class.getDeclaredField("lastSoundCategory"), name = SoundPhysics.class.getDeclaredField("lastSoundName");
            category.setAccessible(true);
            name.setAccessible(true);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, PlaySoundSourceEvent.class, e -> played(category, name, e.getSound(), e.getChannel()));
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, PlayStreamingSourceEvent.class, e -> {
                (own(category, name, e.getSound()) ? STREAM_RIGHT : STREAM_WRONG).increment();
                BY_CHANNEL.remove(e.getChannel());
            });
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious vanilla_sound_start_no_wait: Sound Physics had the "
                    + "sound's own category and name " + RIGHT.sum() + " times, another sound's " + WRONG.sum() + " times; streams " + STREAM_RIGHT.sum() + " and "
                    + STREAM_WRONG.sum() + "; names kept in order " + SoundNames.inOrder + "; file still loading at the start: own " + RIGHT_LOADING.sum()
                    + ", another " + WRONG_LOADING.sum() + "; file ready: own " + (RIGHT.sum() - RIGHT_LOADING.sum()) + ", another "
                    + (WRONG.sum() - WRONG_LOADING.sum()) + "; starts not looked at " + UNSEEN.sum() + "; same sound object started again before it was heard " + TWICE.sum()
                    + "; starts on another thread than the first one " + ELSEWHERE.sum()), "Bons and Furious sound name summary"));
            buffers = (Map<?, ?>) read(SoundBufferLibrary.class, read(SoundEngine.class, read(SoundManager.class, Minecraft.m_91087_().m_91106_(), SoundEngine.class),
                    SoundBufferLibrary.class), Map.class);
            game = Thread.currentThread();
            on = true;
        } catch (Throwable t) {
            LOGGER.warn("Bons and Furious: vanilla_sound_start_no_wait cannot count Sound Physics' names ({})", t.toString());
        }
    }

    /** The one field of this type. */
    private static Object read(Class<?> owner, Object from, Class<?> type) throws ReflectiveOperationException {
        Field found = null;
        for (Field f : owner.getDeclaredFields()) {
            if (f.getType() != type || Modifier.isStatic(f.getModifiers())) continue;
            if (found != null) throw new NoSuchFieldException("two fields of type " + type.getName() + " in " + owner.getName());
            found = f;
        }
        if (found == null) throw new NoSuchFieldException("no field of type " + type.getName() + " in " + owner.getName());
        found.setAccessible(true);
        return found.get(from);
    }

    /** SoundEngine.play, just before it takes its handle and asks for the sound's data. */
    static void starting(SoundInstance sound) {
        if (!on) return;
        boolean loading = false, unknown = false;
        try {
            Object data = sound.m_5891_().m_119796_() ? null : buffers.get(sound.m_5891_().m_119790_());
            loading = !(data instanceof CompletableFuture<?> f && f.isDone());
        } catch (Throwable t) {
            unknown = true;
        }
        Thread here = Thread.currentThread();
        if (here != game) ELSEWHERE.increment();
        synchronized (LAST) {
            Start last = LAST.get(sound);
            Start now = new Start(NUMBER.incrementAndGet(), String.valueOf(sound.m_8070_()), sound.m_7904_().toString(), loading, unknown, last == null ? 0L : last.number, here.getName());
            LAST.put(sound, now);
            if (last != null) TWICE.increment();
            TAKEN.set(now);
            note("start " + now.number + " " + now.category + " " + now.name + (loading ? " loading" : " ready") + (last != null ? " again after " + last.number : ""));
        }
    }

    static Start taken() {
        Start s = TAKEN.get();
        TAKEN.remove();
        return s;
    }

    /** Sound thread: this request got this channel. */
    static void took(Channel channel, EarlyHandleFuture request) {
        if (on && channel != null) BY_CHANNEL.put(channel, request);
    }

    /** Sound Physics' two fields are written (or their write is queued). */
    static void wrote(SoundSource category, String name, boolean queued) {
        if (on) note((queued ? "write queued " : "write ") + category + " " + name);
    }

    private static void note(String what) {
        String line = (System.nanoTime() - ZERO) / 1000L + "us [" + Thread.currentThread().getName() + "] " + what;
        synchronized (EVENTS) {
            EVENTS.addLast(line);
            if (EVENTS.size() > 60) EVENTS.removeFirst();
        }
    }

    private static void played(Field category, Field name, SoundInstance sound, Channel channel) {
        boolean own = own(category, name, sound);
        (own ? RIGHT : WRONG).increment();
        EarlyHandleFuture request = BY_CHANNEL.remove(channel);
        Start s = request == null ? null : request.start;
        if (s == null || s.unknown) {
            UNSEEN.increment();
        } else if (s.loading) {
            (own ? RIGHT_LOADING : WRONG_LOADING).increment();
        }
        synchronized (LAST) {
            Start last = LAST.get(sound);
            if (s != null && last == s) LAST.remove(sound);
        }
        note("played " + (s == null ? "?" : s.number) + " " + sound.m_7904_() + (own ? "" : " with another name"));
        if (own || s != null && s.loading || !SoundNames.inOrder) return;
        StringBuilder text = new StringBuilder();
        synchronized (EVENTS) {
            if (++logged > 40) return;
            for (String line : EVENTS) text.append("\n    ").append(line);
        }
        try {
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait: a ready sound found another name: {} {} found {} {}; start {}; before it:{}", sound.m_8070_(), sound.m_7904_(),
                    category.get(null), name.get(null), s, text);
        } catch (IllegalAccessException e) {
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait: a ready sound found another name: {}", sound.m_7904_());
        }
    }

    private static boolean own(Field category, Field name, SoundInstance sound) {
        try {
            return category.get(null) == sound.m_8070_() && sound.m_7904_().toString().equals(name.get(null));
        } catch (IllegalAccessException e) {
            return false;
        }
    }
}
