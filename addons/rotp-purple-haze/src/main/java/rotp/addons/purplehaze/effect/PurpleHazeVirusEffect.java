package rotp.addons.purplehaze.effect;

import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.purplehaze.PurpleHazeAddon;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.interplay.InterplayConfig;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.EffectCure;

public final class PurpleHazeVirusEffect extends MobEffect {
    public static final int COLOR = 0x883AAA;

    public PurpleHazeVirusEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(
            int duration, int amplifier) {
        int interval = 25 >> Math.max(0, amplifier);
        return interval <= 0 || duration % interval == 0;
    }

    @Override
    public boolean applyEffectTick(
            LivingEntity entity, int amplifier) {
        if (!entity.level().isClientSide() && entity.isAlive()) {
            entity.hurt(
                    entity.damageSources().magic(),
                    Math.max(0, amplifier) + 0.5F);
        }
        return true;
    }

    @Override
    public void fillEffectCures(
            Set<EffectCure> cures,
            MobEffectInstance effectInstance) {
        cures.clear();
    }

    public static boolean applyVirus(
            LivingEntity target,
            int amplifier,
            int duration) {
        return applyVirus(target, amplifier, duration, null, null);
    }

    public static boolean applyVirus(
            LivingEntity target,
            int amplifier,
            int duration,
            @Nullable UUID owner,
            @Nullable UUID field) {
        if (target.level().isClientSide()
                || !target.isAlive()
                || duration <= 0) {
            return false;
        }

        int effectiveDuration = duration;
        int effectiveAmplifier = Math.max(0, amplifier);
        BlockPos position = target.blockPosition();
        if ((target.level().isDay() || (InterplayConfig.enabled("purple_haze_light")
                && Interplay.fieldAt(target.level(), position, Element.LIGHT)))
                && target.level().canSeeSky(position)) {
            effectiveDuration = Math.max(1, duration / 2);
            effectiveAmplifier =
                    Math.round(effectiveAmplifier / 2.0F);
        }

        return apply(target, effectiveAmplifier, effectiveDuration, owner, field);
    }

    public static boolean applyVirusUnattenuated(
            LivingEntity target,
            int amplifier,
            int duration) {
        return applyVirusUnattenuated(target, amplifier, duration, null, null);
    }

    public static boolean applyVirusUnattenuated(
            LivingEntity target,
            int amplifier,
            int duration,
            @Nullable UUID owner,
            @Nullable UUID field) {
        return !target.level().isClientSide()
                && target.isAlive()
                && apply(target, Math.max(0, amplifier), Math.max(1, duration), owner, field);
    }

    private static boolean apply(
            LivingEntity target, int amplifier, int duration, @Nullable UUID owner, @Nullable UUID field) {
        return StandStatusOrigins.applyFromOwner(target, new MobEffectInstance(
                        PurpleHazeAddon.PH_VIRUS,
                        duration,
                        amplifier,
                        false,
                        false,
                        true), owner, owner != null ? field : null);
    }

    static boolean releaseFieldInfection(LivingEntity target, UUID field) {
        MobEffectInstance infection = target.getEffect(PurpleHazeAddon.PH_VIRUS);
        if (infection == null) {
            return false;
        }
        // Removing a live grant removes the active instance or replaces it with the surviving layers.
        StandStatusOrigins.clearGrant(target, field);
        return target.getEffect(PurpleHazeAddon.PH_VIRUS) != infection;
    }
}
