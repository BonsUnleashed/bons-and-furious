package bons.furious.mixin.clockwork_shared_mapper;

import bons.furious.patch.clockwork_shared_mapper.SharedMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctBlockEntity;

/** clockwork_shared_json_mapper (Clockwork 0.5.6, both sides): all gas ducts use one JSON mapper. See SharedMapper. */
@Mixin(value = DuctBlockEntity.class, remap = false)
public abstract class DuctMapperMixin {
    @WrapOperation(method = "<init>", at = @At(value = "NEW", target = "()Lcom/fasterxml/jackson/databind/ObjectMapper;"))
    private ObjectMapper bons$known(Operation<ObjectMapper> original) {
        ObjectMapper known = SharedMapper.ENABLED ? SharedMapper.known() : null;
        return known != null ? known : original.call();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/fasterxml/jackson/module/kotlin/ExtensionsKt;registerKotlinModule(Lcom/fasterxml/jackson/databind/ObjectMapper;)Lcom/fasterxml/jackson/databind/ObjectMapper;"))
    private ObjectMapper bons$configureOnce(ObjectMapper mapper, Operation<ObjectMapper> original) {
        if (!SharedMapper.ENABLED) return original.call(mapper);
        return mapper == SharedMapper.known() ? mapper : SharedMapper.remember(original.call(mapper));
    }
}
