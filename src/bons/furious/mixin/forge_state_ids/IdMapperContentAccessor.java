package bons.furious.mixin.forge_state_ids;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.List;
import net.minecraft.core.IdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** f_122654_ IdMapper.tToId, f_122655_ idToT, f_122653_ nextId. */
@Mixin(value = IdMapper.class, remap = false)
public interface IdMapperContentAccessor {
    @Accessor("f_122654_")
    Object2IntMap<Object> bons$ids();

    @Mutable
    @Accessor("f_122654_")
    void bons$setIds(Object2IntMap<Object> ids);

    @Accessor("f_122655_")
    List<Object> bons$values();

    @Mutable
    @Accessor("f_122655_")
    void bons$setValues(List<Object> values);

    @Accessor("f_122653_")
    int bons$next();

    @Accessor("f_122653_")
    void bons$setNext(int next);
}
