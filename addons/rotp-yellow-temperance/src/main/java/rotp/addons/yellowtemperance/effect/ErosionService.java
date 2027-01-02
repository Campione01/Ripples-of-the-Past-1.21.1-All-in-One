package rotp.addons.yellowtemperance.effect;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.util.functions.DamageUtil;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.YellowTemperanceConfig;
import rotp.addons.yellowtemperance.YellowTemperancePhase1Spec;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class ErosionService {
    public static final String CASTER_KEY =
            "RotpYellowTemperanceErosionCaster";
    // 1.16 YellowTemperanceDamageSource: armor applies, no causing entity.
    public static final ResourceKey<DamageType> EROSION_DAMAGE =
            ResourceKey.create(
                    Registries.DAMAGE_TYPE,
                    YellowTemperanceAddon.id(
                            "yellow_temperance_erosion"));

    private ErosionService() {}

    public static void applyPunch(
            LivingEntity target, LivingEntity caster) {
        if (!valid(target, caster)) {
            return;
        }
        MobEffectInstance current =
                target.getEffect(YellowTemperanceAddon.EROSION);
        int cap = YellowTemperanceConfig
                .ATTACK_MAX_EROSION_LEVEL.get();
        if (current != null
                && current.getAmplifier() >= cap) {
            return;
        }
        int amplifier = current == null
                ? 0
                : Math.min(
                        current.getAmplifier()
                                + YellowTemperanceConfig
                                        .ATTACK_EROSION_INCREASE
                                        .get(),
                        cap);
        apply(
                target,
                caster,
                YellowTemperancePhase1Spec
                        .ATTACK_EROSION_DURATION,
                amplifier, false);
    }

    public static void applyAbsorption(
            LivingEntity target, LivingEntity caster) {
        if (valid(target, caster)
                && !target.hasEffect(
                        YellowTemperanceAddon.EROSION)) {
            apply(
                    target,
                    caster,
                    YellowTemperancePhase1Spec
                            .ATTACK_EROSION_DURATION,
                    0, true);
        }
    }

    public static void tick(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        MobEffectInstance erosion =
                target.getEffect(YellowTemperanceAddon.EROSION);
        if (erosion == null) {
            return;
        }
        if (YellowTemperanceProtection.isProtected(target)) {
            remove(target);
            return;
        }
        if (target.tickCount % 20 == 0) {
            float damage = Math.min(
                    YellowTemperanceConfig.EROSION_MAX_DAMAGE
                            .get().floatValue(),
                    YellowTemperanceConfig.EROSION_BASE_DAMAGE
                            .get().floatValue()
                            + erosion.getAmplifier()
                                    * YellowTemperanceConfig
                                            .EROSION_DAMAGE_PER_LEVEL
                                            .get().floatValue());
            // dealt from the eroded one's own tick, so it is applied in the name of the user who eroded it
            try (var running = StandDamageContext.enter(castersStand(level, casterId(target)))) {
                target.hurt(
                        new DamageSource(
                                DamageUtil.type(level, EROSION_DAMAGE)),
                        damage);
            }
        }
        if (erosion.getDuration()
                <= YellowTemperanceConfig
                        .EROSION_TRIGGER_TICKS.get()) {
            int maximumAmplifier = Math.max(
                    0,
                    YellowTemperanceConfig
                            .EROSION_MAX_LEVEL.get() - 1);
            boolean capped =
                    erosion.getAmplifier() >= maximumAmplifier;
            int nextAmplifier = capped
                    ? maximumAmplifier
                    : erosion.getAmplifier() + 1;
            int duration = capped
                    ? YellowTemperanceConfig
                            .EROSION_RESET_DURATION.get()
                    : target.isOnFire()
                            ? YellowTemperanceConfig
                                    .EROSION_FIRE_RESET_DURATION
                                    .get()
                            : YellowTemperanceConfig
                                    .EROSION_RESET_DURATION.get();
            UUID caster = casterId(target);
            StandStatusOrigins.applyFromOwner(target, new MobEffectInstance(
                    YellowTemperanceAddon.EROSION,
                    duration,
                    nextAmplifier,
                    erosion.isAmbient(),
                    false,
                    erosion.showIcon()), caster, null);
            if (caster != null) {
                target.getPersistentData().putUUID(
                        CASTER_KEY, caster);
            }
        }
    }

    public static void clearOwned(LivingEntity caster) {
        if (caster == null || caster.getServer() == null) {
            return;
        }
        UUID casterId = caster.getUUID();
        for (ServerLevel level :
                caster.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living
                        && casterId.equals(casterId(living))) {
                    remove(living);
                }
            }
        }
    }

    public static void remove(LivingEntity target) {
        if (target == null || target.level().isClientSide()) {
            return;
        }
        target.removeEffect(YellowTemperanceAddon.EROSION);
        target.getPersistentData().remove(CASTER_KEY);
    }

    private static void apply(
            LivingEntity target,
            LivingEntity caster,
            int duration,
            int amplifier, boolean showIcon) {
        StandStatusOrigins.apply(target,
                new MobEffectInstance(
                        YellowTemperanceAddon.EROSION,
                        duration,
                        amplifier,
                        false,
                        false,
                        showIcon),
                caster);
        target.getPersistentData().putUUID(
                CASTER_KEY, caster.getUUID());
    }

    private static boolean valid(
            LivingEntity target, LivingEntity caster) {
        return target != null
                && caster != null
                && !target.level().isClientSide()
                && target.isAlive()
                && !target.isRemoved()
                && !CreatureBonds.isBondedTo(target, caster.getUUID())
                && !YellowTemperanceProtection.isProtected(target);
    }

    @Nullable
    private static StandPower castersStand(ServerLevel level, @Nullable UUID caster) {
        Player user = caster != null ? level.getPlayerByUUID(caster) : null;
        return user != null && YellowTemperanceAddon.isYellowTemperanceUser(user) ? StandPower.get(user) : null;
    }

    @Nullable
    public static UUID casterId(LivingEntity target) {
        return target != null
                && target.getPersistentData().hasUUID(CASTER_KEY)
                        ? target.getPersistentData()
                                .getUUID(CASTER_KEY)
                        : null;
    }
}
