package rotp.addons.kingcrimson.compat.render;

import java.util.List;
import java.util.Set;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class KingCrimsonRenderMixinPlugin implements IMixinConfigPlugin {
    @Override
    public List<String> getMixins() {
        // Avoid giving Mixin an optional target to resolve until the raw host has passed the client-side check.
        return FMLEnvironment.dist == Dist.CLIENT && KingCrimsonRenderHooks.irisCompositeAvailable()
                ? List.of("TimeEraseIrisCompositeMixin") : List.of();
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
