package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport.Kind;
import rotp.core.init.ModSoundEvents;
import rotp.core.mixin.statuseffect.LivingEntityMobEffectStuffAccessor;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.StatusEffectUtil;

final class FriendlySupportEffects {
    private static final List<Holder<MobEffect>> MEAL_REMOVABLE = List.of(
            MobEffects.POISON, MobEffects.WITHER, MobEffects.WEAKNESS, MobEffects.HUNGER, MobEffects.DIG_SLOWDOWN,
            MobEffects.MOVEMENT_SLOWDOWN, MobEffects.CONFUSION, MobEffects.BLINDNESS);
    private static final List<Holder<MobEffect>> LIFE_REMOVABLE = List.of(MobEffects.POISON, MobEffects.WITHER);

    private FriendlySupportEffects() {}

    @Nullable
    static Holder<MobEffect> removableEffect(LivingEntity target) {
        return firstOf(target, MEAL_REMOVABLE);
    }

    static boolean hasHarmfulEffect(LivingEntity target) {
        return target.getActiveEffects().stream().anyMatch(effect -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
    }

    static boolean needsLifeEnergy(LivingEntity target) {
        return target.isOnFire() || firstOf(target, LIFE_REMOVABLE) != null;
    }

    static void apply(Kind kind, LivingEntity target, Mob user, boolean combat) {
        if (!(user.level() instanceof ServerLevel level)) {
            return;
        }
        switch (kind) {
            case PEARL_JAM -> {
                target.heal(4);
                Holder<MobEffect> effect = removableEffect(target);
                if (effect != null) {
                    target.removeEffect(effect);
                }
                PearlJamMobTactic.mealEffects(target);
            }
            case GOLD_EXPERIENCE -> {
                target.heal(combat ? 3 : 2);
                // The shorter, stronger effect hands off to the weaker one for the remaining ticks.
                target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, combat ? 120 : 200, 1), user);
                target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, combat ? 48 : 156, 2), user);
                if (combat) {
                    Holder<MobEffect> effect = firstOf(target, LIFE_REMOVABLE);
                    if (effect != null) {
                        halveRemainingEffect(target, effect);
                    }
                }
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY(0.5D), target.getZ(),
                        10, target.getBbWidth() * 0.5D, target.getBbHeight() * 0.4D, target.getBbWidth() * 0.5D, 0);
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, target.getX(), target.getY(0.5D), target.getZ(),
                        3, target.getBbWidth() * 0.3D, target.getBbHeight() * 0.3D, target.getBbWidth() * 0.3D, 0);
                StandUtil.playSoundToStandHearers(level, null, target.position(),
                        BuiltInRegistries.SOUND_EVENT.wrapAsHolder(ModSoundEvents.GOLD_EXPERIENCE_HEAL.get()),
                        target.getSoundSource(), 1, 1);
            }
            case CREAM_STARTER -> {
                target.heal(combat ? 4 : 6);
                if (combat) {
                    target.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 10 * 20, 0), user);
                }
                CreamStarterMobTactic.sprayEffects(level, user, target);
            }
            case CRAZY_DIAMOND -> throw new IllegalArgumentException("Crazy Diamond heals through its stand action");
        }
    }

    private static void halveRemainingEffect(LivingEntity target, Holder<MobEffect> effect) {
        MobEffectInstance active = target.getEffect(effect);
        if (active == null || active.isInfiniteDuration()) {
            return;
        }
        int reduction = active.getDuration() - active.getDuration() / 2;
        MobEffectInstance layer = active.hiddenEffect;
        while (layer != null && !layer.isInfiniteDuration()) {
            layer = layer.hiddenEffect;
        }
        if (layer == null) {
            StatusEffectUtil.reduceEffect(target, effect, reduction, 0);
            return;
        }

        MobEffectInstance remaining = reduceFiniteLayers(active, reduction);
        if (remaining == active) {
            ((LivingEntityMobEffectStuffAccessor) target).invokeOnEffectUpdated(active, true, null);
        }
        else if (remaining != null) {
            target.forceAddEffect(remaining, null);
        }
    }

    @Nullable
    private static MobEffectInstance reduceFiniteLayers(@Nullable MobEffectInstance layer, int reduction) {
        if (layer == null) {
            return null;
        }
        layer.hiddenEffect = reduceFiniteLayers(layer.hiddenEffect, reduction);
        if (layer.isInfiniteDuration()) {
            return layer;
        }
        layer.duration -= reduction;
        return layer.duration > 0 ? layer : layer.hiddenEffect;
    }


    @Nullable
    private static Holder<MobEffect> firstOf(LivingEntity target, List<Holder<MobEffect>> effects) {
        for (Holder<MobEffect> effect : effects) {
            if (target.hasEffect(effect)) {
                return effect;
            }
        }
        return null;
    }
}
