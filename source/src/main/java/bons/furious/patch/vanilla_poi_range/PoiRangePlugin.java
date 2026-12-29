package bons.furious.patch.vanilla_poi_range;

import bons.pure.config.PureMixinPlugin;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Mixin config plugin of the vanilla_poi_range group: Bons and Furious' standard plugin, plus two questions. Radium's own
 * mixin.ai.poi replaces the same search methods with an indexed version that is bounded already; where it applies, this
 * group stays out.
 * Radium builds its options while its config plugin loads, before any config is prepared, so they are final here.
 * The second question, once PoiManager is finished: does another mod work on the same methods (PoiHooks)?
 * (PoiColumns.KEY is a constant the compiler copies: PoiColumns, which names game classes, is not loaded here.)
 * Ported to 1.21.1: Radium is asked in the same way there. Lithium, which has other class names, is left to the second question.
 */
public final class PoiRangePlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("Bons and Furious");
    private static final String SEARCH = "bons.furious.mixin.vanilla_poi_range.PoiSearchBoundsMixin";
    private static final String RADIUM_POI = "ai.poi.PointOfInterestStorageMixin";
    private final PureMixinPlugin delegate = new PureMixinPlugin();
    private Boolean free;

    @Override
    public void onLoad(String mixinPackage) {
        this.delegate.onLoad(mixinPackage);
    }

    @Override
    public String getRefMapperConfig() {
        return this.delegate.getRefMapperConfig();
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (this.free == null) this.free = radiumLeavesItAlone();
        return this.free && this.delegate.shouldApplyMixin(targetClassName, mixinClassName);
    }

    /** True when Radium is absent or will not apply its own search. */
    private static boolean radiumLeavesItAlone() {
        ClassLoader loader = PoiRangePlugin.class.getClassLoader();
        try {
            Class<?> mod;
            try {
                mod = Class.forName("me.jellysquid.mods.lithium.common.LithiumMod", true, loader);
            } catch (ClassNotFoundException e) {
                return true;
            }
            Object plugin = mod.getField("CONFIG").get(null);
            if (plugin == null) return true;
            Field f = Class.forName("net.caffeinemc.caffeineconfig.AbstractCaffeineConfigMixinPlugin", false, loader).getDeclaredField("config");
            f.setAccessible(true);
            Object config = f.get(plugin);
            if (config == null) return true;
            Object option = config.getClass().getMethod("getEffectiveOptionForMixin", String.class).invoke(config, RADIUM_POI);
            if (option == null || !(Boolean) option.getClass().getMethod("isEnabled").invoke(option)) return true;
            LOGGER.info("Bons and Furious: {} leaves the point-of-interest search to Radium: Radium's own mixin.ai.poi applies", PoiColumns.KEY);
            return false;
        } catch (Throwable t) {
            LOGGER.warn("Bons and Furious: {} could not check Radium's mixin.ai.poi ({}); the point-of-interest search is left unchanged", PoiColumns.KEY, t.toString());
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
        this.delegate.acceptTargets(myTargets, otherTargets);
    }

    @Override
    public List<String> getMixins() {
        return this.delegate.getMixins();
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        this.delegate.preApply(targetClassName, targetClass, mixinClassName, mixinInfo);
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        this.delegate.postApply(targetClassName, targetClass, mixinClassName, mixinInfo);
        if (SEARCH.equals(mixinClassName)) PoiHooks.check(targetClass);
    }
}