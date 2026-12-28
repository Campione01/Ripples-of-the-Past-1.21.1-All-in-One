package rotp.addons.spin.compat;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import rotp.core.core.HookTarget;

/**
 * The provenance kept on every MobEffectInstance only serves D4C's Love Train: without D4C no player carries it. The other Love Train
 * mixins hang on D4C itself, which players update on their own. A mixin whose place there is gone stays out, with one line in the log.
 */
public final class SpinMixinPlugin implements IMixinConfigPlugin {
    private static final String D4C = "rotp_d4c";
    private static final String INCOMING = "Lnet/neoforged/neoforge/event/entity/living/LivingIncomingDamageEvent;";
    private static final String APPLICABLE = "Lnet/neoforged/neoforge/event/entity/living/MobEffectEvent$Applicable;";
    public static final String DAMAGE = "modifyIncomingDamage(" + INCOMING + ")V";
    public static final String DAMAGE_CANCELLED = INCOMING + "setCanceled(Z)V";
    public static final String EFFECT = "onMobEffectApplicable(" + APPLICABLE + ")V";
    public static final String EFFECT_DENIED = APPLICABLE
            + "setResult(Lnet/neoforged/neoforge/event/entity/living/MobEffectEvent$Applicable$Result;)V";
    public static final String PURGE = "tickLoveTrain(Lnet/minecraft/server/level/ServerPlayer;)V";
    public static final String EFFECT_REMOVED = "Lnet/minecraft/server/level/ServerPlayer;removeEffect(Lnet/minecraft/core/Holder;)Z";
    public static final String REPEL = "repelAndIntercept(Lnet/minecraft/server/level/ServerLevel;"
            + "Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;D)V";
    public static final String LIGHT_WALL =
            "interceptLightWallProjectiles(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;)V";
    public static final String PROJECTILE_REMOVED = "Lnet/minecraft/world/entity/projectile/Projectile;isRemoved()Z";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            return switch (mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1)) {
                case "SpinLoveTrainEffectInstanceMixin" -> LoadingModList.get().getModFileById(D4C) != null;
                case "SpinLoveTrainDamageMixin" -> HookTarget.fits(D4C, "spin-love-train-damage",
                        HookTarget.of(targetClassName, true, DAMAGE, DAMAGE_CANCELLED));
                case "SpinLoveTrainEffectsMixin" -> HookTarget.fits(D4C, "spin-love-train-effect",
                        HookTarget.of(targetClassName, true, EFFECT, EFFECT_DENIED));
                case "SpinLoveTrainPurgeMixin" -> HookTarget.fits(D4C, "spin-love-train-purge",
                        HookTarget.of(targetClassName, true, PURGE, EFFECT_REMOVED));
                case "SpinLoveTrainProjectileMixin" -> HookTarget.fits(D4C, "spin-love-train-projectile",
                        HookTarget.of(targetClassName, true, REPEL, PROJECTILE_REMOVED),
                        HookTarget.of(targetClassName, true, LIGHT_WALL, PROJECTILE_REMOVED));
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
