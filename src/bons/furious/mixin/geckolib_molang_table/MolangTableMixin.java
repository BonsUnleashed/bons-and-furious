package bons.furious.mixin.geckolib_molang_table;

import bons.furious.patch.geckolib_molang_table.VariableTable;
import java.util.Map;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.core.molang.LazyVariable;
import software.bernie.geckolib.core.molang.MolangParser;

/** geckolib_molang_table_race (GeckoLib 4.8.4): the shared table of formula variables may be used by several threads. See VariableTable. */
@Mixin(value = MolangParser.class, remap = false)
public abstract class MolangTableMixin {
    @Shadow
    @Final
    @Mutable
    public static Map<String, LazyVariable> VARIABLES;

    @Inject(method = "<clinit>", at = @At(value = "FIELD", opcode = Opcodes.PUTSTATIC, shift = At.Shift.AFTER,
            target = "Lsoftware/bernie/geckolib/core/molang/MolangParser;VARIABLES:Ljava/util/Map;"))
    private static void bons$threadSafeTable(CallbackInfo ci) {
        if (VariableTable.ENABLED) VARIABLES = VariableTable.create(VARIABLES);
    }
}