package bons.furious.patch.forge_armor_texture_path;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bons and Furious switches forge_armor_texture_path (Forge's armour layer) and geckolib_armor_texture_path (GeckoLib's), both
 * client only: the default texture name of an armour piece, "domain:textures/models/armor/material_layer_1.png", is built with
 * String.format for every piece, every layer and every frame. The text depends only on the locale, the format and the values
 * (Strings and small Integers), so each text String.format returned is kept and handed out again for the same values. The
 * mods' answer to getArmorTexture is still asked for every time, with an equal text.
 *
 * The map is read by any thread; entries never change. Material names are a small fixed set; if a mod makes up names, the memory
 * stops growing at LIMIT texts and further ones are formatted as before.
 */
public final class ArmorTextureNames {
    static final int LIMIT = 4096;

    /** One remembered String.format call; NEXT: another one with the same first name in the map. */
    private record Entry(Locale locale, String format, Object[] values, String text, Entry next) {
    }

    private static final ConcurrentHashMap<String, Entry> TEXTS = new ConcurrentHashMap<>();
    private static final AtomicInteger SIZE = new AtomicInteger();

    private ArmorTextureNames() {
    }

    /** Forge's call: String.format(LOCALE, FORMAT, VALUES). */
    public static String format(Locale locale, String format, Object[] values, Operation<String> original) {
        String name = name(values);
        if (name == null || locale == null || format == null) return original.call(locale, format, values);
        String text = find(name, locale, format, values);
        return text != null ? text : keep(name, locale, format, values.clone(), original.call(locale, format, values));
    }

    /** GeckoLib's call: String.format(FORMAT, VALUES), which uses the default format locale. */
    public static String format(String format, Object[] values, Operation<String> original) {
        String name = name(values);
        Locale locale = Locale.getDefault(Locale.Category.FORMAT);
        if (name == null || locale == null || format == null) return original.call(format, values);
        String text = find(name, locale, format, values);
        return text != null ? text : keep(name, locale, format, values.clone(), original.call(format, values));
    }

    /** The value the map is keyed by (the material, second of four values; the overlay type, first of one); null: do not remember. */
    private static String name(Object[] values) {
        if (values == null || values.length == 0) return null;
        for (Object v : values) if (v == null || v.getClass() != String.class && v.getClass() != Integer.class) return null;
        return values[values.length > 1 ? 1 : 0] instanceof String s ? s : null;
    }

    private static String find(String name, Locale locale, String format, Object[] values) {
        search:
        for (Entry e = TEXTS.get(name); e != null; e = e.next) {
            if (e.values.length != values.length || !e.format.equals(format) || !e.locale.equals(locale)) continue;
            for (int i = 0; i < values.length; i++) if (!values[i].equals(e.values[i])) continue search;
            return e.text;
        }
        return null;
    }

    private static String keep(String name, Locale locale, String format, Object[] values, String text) {
        if (text != null && SIZE.get() < LIMIT) {
            SIZE.incrementAndGet();
            TEXTS.compute(name, (k, first) -> new Entry(locale, format, values, text, first));
        }
        return text;
    }
}
