package rotp.addons.wired;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import rotp.core.core.HookTarget;

/**
 * The golden throw hangs on the Spin add-on, which players update on their own. When its place there is gone the mixin stays out,
 * with one line in the log.
 */
public final class WiredMixinPlugin implements IMixinConfigPlugin {
    public static final String THROW = "<init>(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;"
            + "Lnet/minecraft/world/item/ItemStack;Z)V";
    // The field the mixin shadows.
    private static final String GOLDEN = "Lrotp/addons/spin/entity/SteelBallEntity;chargedOrGolden:Z";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            return !mixinClassName.endsWith(".WiredGoldenThrowMixin")
                    || HookTarget.fits("rotp_spin", "wired-golden-throw", HookTarget.of(targetClassName, false, THROW, GOLDEN));
        } catch (LinkageError olderCore) {
            // A core without this check: the mixin goes in unasked, as it always did.
            return true;
        }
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
