package rotp.addons.spicegirl.ability;

import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.subsystems.target.ActionTarget;

import rotp.addons.spicegirl.SpiceGirlAddon;
import rotp.addons.spicegirl.entity.SpiceGirlStandEntity;
import rotp.addons.spicegirl.state.SpiceGirlElasticService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class SpiceGirlHeavyPunchAbility
        extends StandEntityHeavyPunchAbility {
    public static final float LEGACY_EXTRA_KNOCKBACK = 0.5F;
    public static final float LEGACY_UPPER_ANGLE_DEGREES = -10.0F;
    public static final int ELASTIC_DURATION_TICKS = 300;
    public static final int CONFUSION_DURATION_TICKS = 50;

    public SpiceGirlHeavyPunchAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        createActionObj = SpiceGirlHeavyPunch::new;
        // 1.16 SHIFT variation (or its finisher): shouts on sneak too
        setPlaysVoiceLineOnSneak();
    }

    @Override
    public void initActionFromConfig(
            EntityActionInstance action,
            Level level,
            LivingEntity powerUser,
            LivingEntity performer) {
        super.initActionFromConfig(
                action, level, powerUser, performer);
        // 1.16 spice_girl_heavy_punch .shout(SG_PUNCH_HEAVY_VOICE)
        if (!level.isClientSide() && powerUser != null) {
            sayShout(powerUser, SpiceGirlAddon.SG_PUNCH_HEAVY_VOICE);
        }
    }

    public static class SpiceGirlHeavyPunch
            extends StandEntityHeavyPunch {
        public SpiceGirlHeavyPunch(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected void addKnockback(
                DamageSource damageSource) {
            if (damageSource
                    instanceof DamageSourceModified knockback
                    && performer instanceof StandEntity stand) {
                knockback.jojo_ripples$modifyKnockback(
                        getAdditionalHeavyPunchKnockback(stand)
                                + LEGACY_EXTRA_KNOCKBACK,
                        1.0F);
                knockback.jojo_ripples$knockbackXRot(
                        LEGACY_UPPER_ANGLE_DEGREES);
            }
        }

        @Override
        protected void hitEntity(
                ActionTarget target,
                Level level,
                StandEntity stand,
                DamageSource damageSource,
                float damageAmount,
                float explosionRadius) {
            // In 1.16 the strike itself already used the target's new elasticity.
            if (!level.isClientSide()
                    && target.getMainEntity() instanceof LivingEntity living
                    && stand instanceof SpiceGirlStandEntity spiceGirl
                    && stand.getUser() instanceof ServerPlayer owner
                    && stand.canAttack(living)) {
                // Owner T2: past the base reach the effects fall with the strike's damage.
                float reach = StandMeleeReach.strikeFactor(stand, living);
                SpiceGirlElasticService.apply(
                        owner,
                        spiceGirl,
                        living,
                        scaledTicks(elasticDurationTicks(), reach),
                        elasticAmplifier());
                living.addEffect(
                        new MobEffectInstance(
                                MobEffects.CONFUSION,
                                scaledTicks(CONFUSION_DURATION_TICKS, reach),
                                0,
                                false,
                                false,
                                false));
            }
            super.hitEntity(target, level, stand, damageSource, damageAmount, explosionRadius);
        }

        static int scaledTicks(int ticks, float reachFactor) {
            return Math.max(1, Math.round(ticks * reachFactor));
        }

        protected int elasticDurationTicks() {
            return ELASTIC_DURATION_TICKS;
        }

        protected int elasticAmplifier() {
            return 0;
        }
    }
}
