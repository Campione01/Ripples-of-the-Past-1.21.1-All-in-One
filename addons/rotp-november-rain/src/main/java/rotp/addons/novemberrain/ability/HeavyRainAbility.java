package rotp.addons.novemberrain.ability;

import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.addons.novemberrain.NovemberRainZones;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class HeavyRainAbility extends NovemberRainStandAbility {
    public static final ResourceKey<DamageType> CRUSHING_RAIN = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("rotp_nr", "crushing_rain"));
    public static final double RAIN_RADIUS = NovemberRainZones.RADIUS;
    public static final float DAMAGE = 10.0F;
    public static final float STAMINA_COST_TICK = 10.0F;
    public static final int COOLDOWN = 160;
    public static final int RESOLVE_LEVEL = 2;
    public static final int RECOVERY_TICKS = 20;

    public HeavyRainAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, new Spec()
                .staminaCostTick(STAMINA_COST_TICK)
                .cooldown(COOLDOWN)
                .resolveLevelToUnlock(RESOLVE_LEVEL)
                .holdType()
                .standRecoveryTicks(RECOVERY_TICKS)
                .pose(RAIN_ANIM));
    }

    @Override
    protected void standTickPerform(NovemberRainAction action, Level level, StandEntity stand, LivingEntity user) {
        if (!(level instanceof ServerLevel)) {
            return;
        }
        DamageSource rain = level.damageSources().source(CRUSHING_RAIN, stand, user);
        LivingEntity followed = stand instanceof NovemberRainStandEntity nr ? nr.followedTarget() : null;
        if (followed != null && !followed.isMultipartEntity()) {
            if (followed.isAlive() && NovemberRainZones.canStrike(stand, followed)) {
                crushTarget(followed, followed, rain);
            }
            return;
        }
        // the floor takes only ordinary rain's slab damage (RainWater); digging is the rain thread's alone
        for (var hit : rainHits(stand, user, followed, entity -> NovemberRainZones.canStrike(stand, entity))) {
            crushTarget(hit.contact(), hit.owner(), rain);
        }
    }

    private static void crushTarget(Entity contact, Entity entity, DamageSource rain) {
        if (!mayHurt(entity, rain)) {
            return;
        }
        contact.hurt(rain, DAMAGE);
        if (entity instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 3, false, false, false));
        }
    }
}
