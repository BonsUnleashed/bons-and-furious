package bons.portprobe;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Development-only (never shipped), 1.1.0+mc1.21.1 port: the probe's own mixins apply only in the fixtures that ask for them by a
 * system property (bons.portprobe.mixin.ForeignFillProbe110: -Dbons_and_furious.foreignFill110=true).
 */
public final class ProbeMixinPlugin implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.equals("bons.portprobe.mixin.ForeignFillProbe110")) return Boolean.getBoolean("bons_and_furious.foreignFill110");
        if (mixinClassName.equals("bons.portprobe.mixin.ForeignFillLateProbe112")) return Boolean.getBoolean("bons_and_furious.foreignFillLate112");
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
