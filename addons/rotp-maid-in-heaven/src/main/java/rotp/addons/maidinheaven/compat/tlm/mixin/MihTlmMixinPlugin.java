package rotp.addons.maidinheaven.compat.tlm.mixin;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

public final class MihTlmMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".MihArrowHitMixin") || mixinClassName.endsWith(".MihArrowItemMixin")
                || mixinClassName.endsWith(".MihOwnerArrowMixin") || mixinClassName.endsWith(".MihMeteoriteMixin")
                || mixinClassName.endsWith(".MihRecoveryMixin") || mixinClassName.endsWith(".MihStandChangeMixin")) {
            return true;
        }
        if (mixinClassName.endsWith(".MihTaskNameMixin")) {
            return TlmHooks.mayApplyClientMixin(TlmHooks.TASK_NAME);
        }
        if (mixinClassName.endsWith(".MihTaskRowNameMixin")) {
            return TlmHooks.mayApplyClientMixin(TlmHooks.TASK_ROW_NAME);
        }
        return TlmHooks.mayApplyMaidTaskMixin();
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
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
