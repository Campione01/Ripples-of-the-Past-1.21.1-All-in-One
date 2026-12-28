package rotp.addons.novemberrain.ability;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainZones;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class LightRainAbility extends NovemberRainStandAbility {
    public static final double RAIN_RADIUS = NovemberRainZones.RADIUS;
    public static final float DAMAGE = 1.5F;
    public static final float STAMINA_COST_TICK = 2.0F;
    public static final int COOLDOWN = 40;
    public static final int RECOVERY_TICKS = 20;
    public static final int PARTICLES_PER_TICK = 20;
    public static final int SLOW_DURATION_TICKS = 5;
    public static final int SLOW_AMPLIFIER = 1;

    public LightRainAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .holdType()
                .staminaCostTick(STAMINA_COST_TICK)
                .cooldown(COOLDOWN)
                .standRecoveryTicks(RECOVERY_TICKS)
                .pose(RAIN_ANIM));
    }

    /** The rain thread while the Stand's crosshair rests on a block the thread reaches (RainThreadAbility). */
    @Override
    public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
        if (abilities != null && context instanceof StandPower power && power.getUser() != null
                && power.getSummonedStandEntity() != null
                && abilities.getContextVariation(NovemberRainAddon.RAIN_THREAD_NAME) instanceof RainThreadAbility thread
                && thread.aimedHit(power.getSummonedStandEntity(), power.getUser()) != null) {
            return thread;
        }
        return super.replaceWithSubAbility(context, abilities);
    }

    @Override
    protected void standTickPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (level.isClientSide()) {
            return;
        }
        for (var hit : rainHits(stand, user, null, entity -> NovemberRainZones.canStrike(stand, entity))) {
            Entity entity = hit.owner();
            DamageSource rain = level.damageSources().source(DamageTypes.FALLING_ANVIL, stand, user);
            if (!mayHurt(entity, rain)) {
                continue;
            }
            hit.contact().hurt(rain, DAMAGE);
            if (entity instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(
                        MobEffects.MOVEMENT_SLOWDOWN, SLOW_DURATION_TICKS, SLOW_AMPLIFIER, false, false, false));
            }
        }
    }
}
