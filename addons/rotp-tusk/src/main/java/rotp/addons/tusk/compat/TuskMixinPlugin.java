package rotp.addons.tusk.compat;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Preflights the Iris branch even when Mixin cannot find its optional target. */
public final class TuskMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LoggerFactory.getLogger(TuskMixinPlugin.class);
    private static final String IRIS_MIXIN = "rotp.addons.tusk.mixin.client.IrisTuskHandsMixin";
    private boolean irisHands;

    @Override
    public void onLoad(String mixinPackage) {
        if (FMLEnvironment.dist.isClient()) {
            LoadingModList mods = LoadingModList.get();
            var iris = mods == null ? null : mods.getModFileById(IrisHandHook.HOST);
            irisHands = IrisHandHook.allow(iris != null,
                    () -> Files.readAllBytes(iris.getFile().findResource(IrisHandHook.OWNER + ".class")), LOGGER::warn);
        }
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !IRIS_MIXIN.equals(mixinClassName) || irisHands;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
