package rotp.addons.thefool;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.thefool.sand.ClientSandState;
import rotp.addons.thefool.sand.SandData;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Sand Gliding and Sand Armor: clicks in the user's own Stand slot that switch a personal state on and off (donor StandAction
 * with autoSummonStand). Switching off costs no sand or stamina. The upkeep is paid per tick in TheFoolEvents.
 */
public final class FoolToggleAbility extends Ability {
    public enum Kind {
        GLIDE("sand_glide", 1, 10, 20),
        ARMOR("sand_armor", 3, 30, 40);

        public final String id;
        public final int resolve;
        public final float stamina;
        public final int cooldown;

        Kind(String id, int resolve, float stamina, int cooldown) {
            this.id = id;
            this.resolve = resolve;
            this.stamina = stamina;
            this.cooldown = cooldown;
        }
    }

    private final Kind kind;

    public FoolToggleAbility(AbilityType<?> type, AbilityId id, Kind kind) {
        super(type, id);
        this.kind = kind;
        usageGroup = AbilityUsageGroup.UTILITY;
        resolveLevelToUnlock(kind.resolve);
        // donor cooldown(0, n, 1.0F): Resolve does not shorten it, Creative skips it
        cooldown(0, kind.cooldown, 1.0F);
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        return user != null && isActive(user) ? 0 : kind.stamina;
    }

    private boolean isActive(LivingEntity user) {
        if (user.level().isClientSide()) {
            return kind == Kind.GLIDE ? ClientSandState.gliding : ClientSandState.armorActive;
        }
        return kind == Kind.GLIDE ? SandData.isGliding(user) : SandData.isArmorActive(user);
    }

    private static boolean canGlide(LivingEntity user) {
        return !user.onGround() && !user.isInWater() && !user.isInLava() && !user.isPassenger();
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck stun = checkPerformerStun(context);
        if (!stun.isPositive() || !(context instanceof StandPower power) || power.getUser() == null) {
            return stun;
        }
        LivingEntity user = power.getUser();
        if (isActive(user)) {
            return ConditionCheck.POSITIVE;
        }
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        if (kind == Kind.GLIDE) {
            if (!canGlide(user)) {
                return ConditionCheck.createNegative(Component.translatable("rotp_the_fool.message.glide_needs_air"));
            }
            return SandUtil.requireBoth(user, power, cfg.costGlideTick.get() * 10, kind.stamina);
        }
        return SandUtil.requireBoth(user, power, cfg.costArmorTick.get() * 10, kind.stamina);
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide()) {
            return;
        }
        StandPower power = StandPower.get(user);
        if (power == null) {
            return;
        }
        if (isActive(user)) {
            if (kind == Kind.GLIDE) {
                SandData.setGlideTicks(user, 0);
            }
            else {
                SandData.setArmorTicks(user, 0);
            }
            return;
        }
        if (kind == Kind.GLIDE && !canGlide(user)) {
            return;
        }
        if (!power.isSummoned() && power.getPowerType() != null) {
            power.getPowerType().summon(user, power);
        }
        if (!power.isSummoned()) {
            return;
        }
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        int upkeep = kind == Kind.GLIDE ? cfg.costGlideTick.get() : cfg.costArmorTick.get();
        if (!SandManager.canAfford(user, upkeep)) {
            return;
        }
        if (kind == Kind.GLIDE) {
            SandData.setGlideTicks(user, 1);
            SandData.setGlideImproved(user, power.getResolveLevel() >= 3);
            SandData.setLastGlideTime(user, level.getGameTime());
            user.fallDistance = 0.0F;
        }
        else {
            SandData.setArmorTicks(user, cfg.armorMaxTicks.get());
            SandData.setArmorImproved(user, power.getResolveLevel() >= 3);
        }
        StandAbilityStamina.consume(this, power, kind.stamina, false);
    }
}
