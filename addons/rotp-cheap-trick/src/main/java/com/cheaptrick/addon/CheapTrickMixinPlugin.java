package com.cheaptrick.addon;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import rotp.core.core.HookTarget;

/**
 * The disc mixins hang on two other add-ons, which players update on their own. A mixin whose place there is gone stays out, with
 * one line in the log.
 */
public final class CheapTrickMixinPlugin implements IMixinConfigPlugin {
    public static final String ON_DISC =
            "onDisc(Lnet/neoforged/neoforge/event/entity/player/PlayerInteractEvent$RightClickItem;)V";
    public static final String DISC_STAND = "Lrotp/core/mechanics/standdisc/StandDiscItem;"
            + "getStandInstance(Lnet/minecraft/world/item/ItemStack;)Lrotp/core/powersystem/standpower/StandInstance;";
    public static final String PERFORM = "actionPerformStart()V";
    public static final String HAS_POWER = "Lrotp/core/powersystem/standpower/StandPower;hasPower()Z";
    public static final String EXTRACT = "extract(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lrotp/core/powersystem/standpower/StandPower;Lrotp/core/powersystem/standpower/StandPower;)Z";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            return switch (mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1)) {
                case "TemporaryDiscMixin" -> HookTarget.fits("rotp_tempdisc", "cheap-trick-temporary-disc",
                        HookTarget.of(targetClassName, true, ON_DISC, DISC_STAND));
                case "WhitesnakeDiscMixin" -> HookTarget.fits("rotp_whitesnake", "cheap-trick-whitesnake-disc",
                        HookTarget.of(targetClassName, false, PERFORM, HAS_POWER),
                        HookTarget.of(targetClassName, false, EXTRACT, null));
                default -> true;
            };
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
