package bons.furious.patch.sapience_lookup_cache;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * sapience_lookup_cache_concurrent (Sapience 1.0.0): the map behind ReflectionHelper's two caches. They keep a field or method per name,
 * are only used through computeIfAbsent and are never walked, emptied or changed otherwise.
 *
 * <p>A name that is there is answered without a lock. A name that is missing is looked up without a lock as well: the lookup is Forge's, which
 * may load classes, and nothing should wait for that behind a lock. Two threads can then look up the same name at the same moment; both find
 * the same field, the first one stays. As with a HashMap a lookup that throws leaves nothing behind.
 */
public final class LookupMap<K, V> extends ConcurrentHashMap<K, V> {
    private static final long serialVersionUID = 1L;

    @Override
    public V computeIfAbsent(K key, Function<? super K, ? extends V> lookup) {
        V known = this.get(key);
        if (known != null) return known;
        V found = lookup.apply(key);
        if (found == null) return null;
        known = this.putIfAbsent(key, found);
        return known != null ? known : found;
    }
}
