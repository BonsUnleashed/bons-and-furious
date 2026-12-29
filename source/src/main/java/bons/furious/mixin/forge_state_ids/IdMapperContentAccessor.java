package bons.furious.mixin.forge_state_ids;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import java.util.List;
import net.minecraft.core.IdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * forge_snapshot_same_state_ids: the two containers of a number table and its next number.
 *
 * <p>Ported to 1.21.1: tToId is a Reference2IntMap, which compares by identity on its own.
 */
@Mixin(value = IdMapper.class, remap = false)
public interface IdMapperContentAccessor {
    @Accessor("tToId")
    Reference2IntMap<Object> bons$ids();

    @Mutable
    @Accessor("tToId")
    void bons$setIds(Reference2IntMap<Object> ids);

    @Accessor("idToT")
    List<Object> bons$values();

    @Mutable
    @Accessor("idToT")
    void bons$setValues(List<Object> values);

    @Accessor("nextId")
    int bons$next();

    @Accessor("nextId")
    void bons$setNext(int next);
}
