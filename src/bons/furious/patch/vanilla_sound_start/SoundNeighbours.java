package bons.furious.patch.vanilla_sound_start;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * vanilla_sound_start_no_wait: the other mods on the way of a sound. Minecraft's wait also means that everything the sound thread was given
 * for one sound is done before the game starts the next one. Code that hands something over outside the queue can lean on that.
 *
 * <p>READ lists the mixins whose code was read for this. All but two only use values that travel with the sound. Sound Physics:
 * see SoundNames. Ribbits: the work of an instrument sound looks through the game's list of playing sounds, so the start right after one
 * waits, as every start did. Supplementaries' song recorder notes each note block sound on the sound thread with the game time it reads there, so
 * while it records every start waits. With a mixin in these classes that is not on the list the switch does nothing (one line in the log).
 */
public final class SoundNeighbours {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OURS = "bons.furious.mixin.", RIBBITS = "com.yungnickyoung.minecraft.ribbits.client.sound.InstrumentSoundInstance";
    private static final Set<String> READ = Set.of(
            "com.sonicether.soundphysics.mixin.SoundSystemMixin", "com.sonicether.soundphysics.mixin.SourceMixin",
            "com.sonicether.soundphysics.mixin.ChannelAccessor", "com.sonicether.soundphysics.mixin.LibraryMixin",
            "com.yungnickyoung.minecraft.ribbits.mixin.mixins.client.music.SoundEngineMixin",
            "com.yungnickyoung.minecraft.ribbits.mixin.mixins.client.music.ChannelMixin",
            "com.github.alexmodguy.alexscaves.mixin.client.SoundEngineMixin", "com.github.alexthe666.citadel.mixin.client.SoundEngineMixin",
            "com.finderfeed.fdlib.mixin.SoundEngineMixin", "com.finderfeed.fdlib.mixin.ChannelMixin", "com.finderfeed.fdlib.mixin.ChannelAccessMixin",
            "org.valkyrienskies.mod.mixin.feature.sound.client.MixinSoundEngine", "org.valkyrienskies.mod.mixin.feature.sound.client.MixinChannel",
            "vazkii.botania.mixin.client.SoundEngineMixin", "eu.ha3.presencefootsteps.mixins.MSoundSystem",
            "org.vivecraft.mixin.client_vr.sounds.SoundEngineVRMixin", "org.vivecraft.mixin.client_vr.blaze3d.audio.LibraryVRMixin",
            "net.IAteMinecraft.increaseaudiostreams.mixin.LibraryMixin", "earth.terrarium.adastra.mixins.client.SoundEngineAccessor",
            "com.telepathicgrunt.the_bumblezone.mixin.client.SoundEngineAccessor");
    private static final ClassValue<Boolean> LOOKS_AROUND = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) if (c.getName().equals(RIBBITS)) return true;
            return false;
        }
    };
    private static final String RECORDER = "net.mehvahdjukaar.supplementaries.common.misc.songs.SongsManager";
    /** Supplementaries' "a song is being recorded", or null without that mod. Set once, before known. */
    private static Field recording;
    private static volatile Boolean known;
    private static volatile boolean nextWaits;

    private SoundNeighbours() {
    }

    /**
     * SoundEngine.play, when it needs a handle for this sound: may this start go ahead without waiting? alone: no other thread can get between the steps
     * of this start (EngineTurns). This path is made for one start after the other, so any other start waits, as in Minecraft.
     */
    public static boolean clear(SoundInstance sound, boolean alone) {
        Boolean k = known;
        if (k == null) known = k = check();
        if (EarlyHandleFuture.METRICS) SoundNameCheck.starting(sound);
        if (!k) return false;
        boolean waits = nextWaits, next = LOOKS_AROUND.get(sound.getClass());
        if (!alone) {
            if (next) nextWaits = true;                   // its work may still be to come when the next sound starts
            return false;
        }
        if (waits != next) nextWaits = next;
        return !waits && !recording();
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
        if (EarlyHandleFuture.METRICS && SoundNames.STATE != SoundNames.ABSENT) SoundNameCheck.start();
        if (SoundNames.STATE == SoundNames.UNKNOWN) {
            LOGGER.info("Bons and Furious: vanilla_sound_start_no_wait stands down (Sound Physics is there without this switch's hook)");
            return false;
        }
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
