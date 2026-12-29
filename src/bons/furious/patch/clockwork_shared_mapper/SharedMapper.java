package bons.furious.patch.clockwork_shared_mapper;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Bons and Furious switch clockwork_shared_json_mapper (Clockwork 0.5.6, both sides).
 *
 * Every gas duct block creates its own JSON mapper (Jackson) to read and write the names of its connections. A mapper is made
 * to be shared: it learns how to handle a class once and keeps that, about 1.5 MB each here, and it is safe to use from several
 * threads as long as nobody changes its settings. Clockwork configures all of them the same way and never changes one.
 * With the switch all ducts use one mapper. The text they read and write is the same.
 * Runtime flag -Dbons_and_furious.clockworkSharedJsonMapper=false. No Clockwork code is carried.
 */
public final class SharedMapper {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.clockworkSharedJsonMapper", "true"));
    private static volatile ObjectMapper shared;

    private SharedMapper() {}

    public static ObjectMapper known() {
        return shared;
    }

    public static synchronized ObjectMapper remember(ObjectMapper configured) {
        if (shared == null) shared = configured;
        return shared;
    }
}
