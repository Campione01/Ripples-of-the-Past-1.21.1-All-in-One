package rotp.addons.kingcrimson.compat.voxy;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Selects all the far-terrain mixins together before any of their targets are transformed. It asks the loader's mod
 * list and reads class files as bytes: loading a class of Voxy, Sodium or Iris here would break other mods' mixins.
 */
public final class KcVoxyMixinPlugin implements IMixinConfigPlugin {
    private static final String PACKAGE = "rotp.addons.kingcrimson.compat.voxy.mixin.";
    private KcVoxyHostHooks.Routes routes = KcVoxyHostHooks.Routes.ABSENT;

    @Override
    public void onLoad(String mixinPackage) {
        LoadingModList mods = LoadingModList.get();
        routes = KcVoxyHostHooks.decide(FMLLoader.getDist().isClient(),
                id -> mods != null && mods.getModFileById(id) != null, Boolean.getBoolean("rotp.kcvoxy.trace"),
                Boolean.getBoolean("rotp.kcvoxy.probe"), (id, entry) -> {
                    // The loader selects the mod file, including Sodium's code JAR mounted by its discovery service.
                    var mod = mods.getModFileById(id);
                    return mod == null ? null : Files.readAllBytes(mod.getFile().findResource(entry));
                }, KcVoxyStatus::unavailable, KcVoxyStatus::separateAddon);
        KcVoxyStatus.setRoutes(routes);
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String name = mixinClassName.startsWith(PACKAGE) ? mixinClassName.substring(PACKAGE.length()) : mixinClassName;
        return routes.applies(targetClassName.replace('.', '/'), name);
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
