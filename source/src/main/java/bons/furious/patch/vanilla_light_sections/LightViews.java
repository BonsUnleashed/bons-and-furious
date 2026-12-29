package bons.furious.patch.vanilla_light_sections;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.AbstractObjectSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectIterators;
import net.minecraft.world.level.chunk.DataLayer;

/** Entry sets of LightSections and TopSections: a finished copy that refuses changes. */
final class LightViews {
    private LightViews() {
    }

    static final class Entries extends AbstractObjectSet<Long2ObjectMap.Entry<DataLayer>> implements Long2ObjectMap.FastEntrySet<DataLayer> {
        private final Long2ObjectOpenHashMap<DataLayer> map;

        Entries(Long2ObjectOpenHashMap<DataLayer> map) {
            this.map = map;
        }

        @Override
        public ObjectIterator<Long2ObjectMap.Entry<DataLayer>> iterator() {
            return ObjectIterators.unmodifiable(this.map.long2ObjectEntrySet().iterator());
        }

        @Override
        public ObjectIterator<Long2ObjectMap.Entry<DataLayer>> fastIterator() {
            return ObjectIterators.unmodifiable(this.map.long2ObjectEntrySet().fastIterator());
        }

        @Override
        public int size() {
            return this.map.size();
        }
    }

    static final class Tops extends AbstractObjectSet<Long2IntMap.Entry> implements Long2IntMap.FastEntrySet {
        private final Long2IntOpenHashMap map;

        Tops(Long2IntOpenHashMap map) {
            this.map = map;
        }

        @Override
        public ObjectIterator<Long2IntMap.Entry> iterator() {
            return ObjectIterators.unmodifiable(this.map.long2IntEntrySet().iterator());
        }

        @Override
        public ObjectIterator<Long2IntMap.Entry> fastIterator() {
            return ObjectIterators.unmodifiable(this.map.long2IntEntrySet().fastIterator());
        }

        @Override
        public int size() {
            return this.map.size();
        }
    }
}
