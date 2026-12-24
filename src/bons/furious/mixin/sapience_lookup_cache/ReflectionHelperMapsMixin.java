package bons.furious.mixin.sapience_lookup_cache;

import bons.furious.patch.sapience_lookup_cache.LookupMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * sapience_lookup_cache_concurrent (Sapience 1.0.0, both sides; kind fix): at the RETURN of ReflectionHelper's static initialiser, which only
 * creates its two maps as HashMaps, both become LookupMaps. World generation threads fill them at the same moment when they build the first
 * animals of a start; a HashMap then throws a ConcurrentModificationException, the chunk is never finished and the server waits for it. The
 * assignment happens inside the static initialiser, before any other code can see the fields. Carries none of Sapience's code.
 */
@Mixin(targets = "com.infamous.sapience.util.ReflectionHelper", remap = false)
public abstract class ReflectionHelperMapsMixin {
    @Shadow
    @Final
    @Mutable
    private static Map<String, Method> CACHED_METHODS;
    @Shadow
    @Final
    @Mutable
    private static Map<String, Field> CACHED_FIELDS;

    @Inject(method = "<clinit>", at = @At("RETURN"), require = 1, allow = 1)
    private static void bons$concurrentMaps(CallbackInfo ci) {
        CACHED_METHODS = new LookupMap<>();
        CACHED_FIELDS = new LookupMap<>();
    }
}
