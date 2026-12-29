package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * vanilla_sound_start_no_wait: the other mods on the way of a sound. Minecraft's wait also means that everything the sound thread was given
 * for one sound is done before the game starts the next one. Code that hands something over outside the queue can lean on that.
 *
 * <p>READ lists the mixins whose code was read for this. Immersive Engineering 12.4.2: both of its methods multiply a volume by the
 * earmuffs' factor, on the game's own thread, from the sound they are given. Supplementaries' song recorder notes each note block sound
 * on the sound thread with the game time it reads there, so while it records every start waits. With a mixin in these classes that is not on the
 * list (Sound Physics Remastered, Ribbits, Vivecraft and others) the switch does nothing (one line in the log).
 *
 * <p>Ported to 1.21.1: a new list, because only builds for 1.21.1 that were read may stand on it.
 */
public final class SoundNeighbours {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OURS = "bons.furious.mixin.";
    private static final Set<String> READ = Set.of("blusunrize.immersiveengineering.mixin.coremods.client.SoundEngineMixin");
    private static final String RECORDER = "net.mehvahdjukaar.supplementaries.common.misc.songs.SongsManager";
    /** Supplementaries' "a song is being recorded", or null without that mod. Set once, before known. */
    private static Field recording;
    private static volatile Boolean known;

    private SoundNeighbours() {
    }

    /**
     * SoundEngine.play, when it needs a handle for a sound: may this start go ahead without waiting? alone: no other thread can get between the steps
     * of this start (EngineTurns). This path is made for one start after the other, so any other start waits, as in Minecraft.
     */
    public static boolean clear(boolean alone) {
        Boolean k = known;
        if (k == null) known = k = check();
        return k && alone && !recording();
    }

    private static boolean recording() {
        Field f = recording;
        if (f == null) return false;
        try {
            return f.getBoolean(null);
        } catch (Throwable t) {
            return true;
        }
    }

    /** The recorder's flag; null when that mod is not there. Another layout of the class is an error: then nobody knows when it records. */
    static Field recorder(String name) throws ReflectiveOperationException {
        Class<?> c;
        try {
            c = Class.forName(name, false, SoundNeighbours.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
        Field f = c.getDeclaredField("isRecording");
        if (f.getType() != boolean.class || !Modifier.isStatic(f.getModifiers())) throw new NoSuchFieldException("isRecording is not a static boolean");
        f.setAccessible(true);
        return f;
    }

    private static synchronized boolean check() {
        if (known != null) return known;
        try {
            recording = recorder(RECORDER);
        } catch (Throwable t) {
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait stands down (Supplementaries' song recorder is not the one it knows: {})", t.toString());
            return false;
        }
        try {
            Set<String> unknown = unknown(SoundEngine.class, ChannelAccess.class, ChannelAccess.ChannelHandle.class, Channel.class, Library.class);
            if (unknown.isEmpty()) return true;
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait stands down (mixins it was not tested with: {})", String.join(", ", unknown));
        } catch (Throwable t) {
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait stands down (could not list the mixins in the sound classes: {})", t.toString());
        }
        return false;
    }

    /** The mixins merged into these classes that are not on the list. */
    public static Set<String> unknown(Class<?>... classes) {
        Set<String> found = new TreeSet<>();
        for (Class<?> c : classes) {
            for (Method m : c.getDeclaredMethods()) {
                MixinMerged merged = m.getAnnotation(MixinMerged.class);
                if (merged != null && !merged.mixin().startsWith(OURS) && !READ.contains(merged.mixin())) found.add(merged.mixin());
            }
        }
        return found;
    }
}
