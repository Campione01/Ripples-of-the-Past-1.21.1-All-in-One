package rotp.addons.sbrextras;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import rotp.core.core.HookTarget;

/**
 * Two of the cigarette mixins hang on other add-ons, which players update on their own. A mixin whose place there is gone stays out,
 * with one line in the log.
 */
public final class ExtrasMixinPlugin implements IMixinConfigPlugin {
    public static final String SMOKE_BOMB = "smokeBomb(Lnet/minecraft/server/level/ServerLevel;"
            + "Lrotp/core/powersystem/standpower/entity/StandEntity;Lnet/minecraft/world/entity/LivingEntity;)V";
    public static final String ADD_ENTITY =
            "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z";
    public static final String MOUTH_LAYER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
            + "ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            return switch (mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1)) {
                case "BnrwkSmokeMixin" -> HookTarget.fits("rotp_bnrwk", "sbr-extras-smoke-bomb",
                        HookTarget.of(targetClassName, true, SMOKE_BOMB, ADD_ENTITY));
                case "NextAlbumMouthMixin" -> HookTarget.fits("rotp_nextalbum", "sbr-extras-lit-cigarette",
                        HookTarget.of(targetClassName, false, MOUTH_LAYER, null));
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
