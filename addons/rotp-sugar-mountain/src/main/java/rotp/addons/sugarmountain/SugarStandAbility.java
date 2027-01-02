package rotp.addons.sugarmountain;

import java.util.function.Predicate;
import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import rotp.core.api.stand.StandUserSize;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.subsystems.target.StandPrecisionRay;

final class SugarStandAbility extends Ability {
    enum Move {
        TRIBUTE(16, 30, 120),
        HONESTY(14, 25, 100),
        SPRING(6, 60, 6000),
        TRADE(6, 10, 40);

        final int range;
        final int cost;
        final int cooldown;

        Move(int range, int cost, int cooldown) {
            this.range = range;
            this.cost = cost;
            this.cooldown = cooldown;
        }
    }

    /** How far a refusal looks along the view for what is out of the move's reach. */
    private static final double SEEN_BLOCKS = 64;

    private final Move move;

    SugarStandAbility(AbilityType<?> type, AbilityId id, Move move) {
        super(type, id);
        this.move = move;
        cooldown(move.cooldown, 0);
        resolveLevelToUnlock(0);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return move.cost;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (!(context instanceof StandPower power) || power.getPowerType() != SugarStand.TYPE.get()
                || !power.isSummoned()) {
            return ConditionCheck.NEGATIVE;
        }
        return checkPerformerStun(context);
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level instanceof ServerLevel) {
            LivingEntity target = move == Move.SPRING ? null : aimed(user);
            if (!use(user, target) && user instanceof ServerPlayer player && checkConditions(StandPower.get(user)).isPositive()) {
                String refusal = refusal(player, target);
                if (refusal != null) {
                    player.displayClientMessage(Component.translatable(
                            "message.rotp_sugarmountain.refuse." + refusal), true);
                }
            }
        }
    }

    /** Why {@link #use} did nothing, though the Stand itself was ready; null for a target it may not be used on. */
    @Nullable
    private String refusal(ServerPlayer user, @Nullable LivingEntity target) {
        if (move == Move.TRADE && !FairTrade.needsTrade(user)) {
            return "no_reward";
        }
        if (move == Move.SPRING) {
            if (user.pick(range(user), 1.0F, false).getType() == HitResult.Type.BLOCK) {
                return "no_space";
            }
            return user.pick(SEEN_BLOCKS, 1.0F, false).getType() == HitResult.Type.BLOCK ? "too_far" : "no_target";
        }
        if (target == null) {
            return along(user, SEEN_BLOCKS).getEntity() != null ? "too_far" : "no_target";
        }
        if (user.distanceToSqr(target) > Mth.square(range(user))) {
            return "too_far";
        }
        if (move == Move.TRIBUTE && Tribute.stillOwes(user, target)) {
            return "already_indebted";
        }
        return move == Move.TRADE && FairTrade.holdsNoFood(user, target) ? "no_food" : null;
    }

    private double range(LivingEntity user) {
        return move.range * StandUserSize.stand(user).reachScale();
    }

    boolean use(LivingEntity user, @Nullable LivingEntity target) {
        StandPower power = StandPower.get(user);
        if (!(user.level() instanceof ServerLevel) || !user.isAlive() || power == null
                || !power.canUsePower(this) || !isAbilityUnlocked(power) || !checkConditions(power).isPositive()) {
            return false;
        }
        boolean success;
        if (move == Move.SPRING) {
            HitResult hit = user.pick(range(user), 1.0F, false);
            success = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                    && PortableSpring.plant(user, block.getBlockPos());
        }
        else {
            if (target == null || target == user || !target.isAlive() || target.level() != user.level()
                    || user.distanceToSqr(target) > Mth.square(range(user)) || !user.hasLineOfSight(target)) {
                return false;
            }
            success = switch (move) {
                case TRIBUTE -> Tribute.cast(user, target);
                case HONESTY -> Tribute.test(user, target);
                case TRADE -> FairTrade.offer(user, target);
                case SPRING -> false;
            };
        }
        if (success) {
            StandAbilityStamina.consume(this, power, move.cost, false);
            setCooldownOnUse(power);
        }
        return success;
    }

    @Nullable
    private LivingEntity aimed(LivingEntity user) {
        ActionTarget hit = PlayerClientBroadcastedSettings.isStandAimAssistEnabled(user)
                ? StandPrecisionRay.closestWithPriority(StandPrecisionRay.clipTargets(user, range(user),
                        eligible(user), 0, SugarStand.TYPE.get().getStandStats().precision(), true))
                : along(user, range(user));
        Entity entity = hit.getEntity();
        if (entity instanceof StandEntity stand) {
            return stand.getUser();
        }
        return entity instanceof LivingEntity living ? living : null;
    }

    private static Predicate<Entity> eligible(LivingEntity user) {
        return e -> e instanceof LivingEntity living && e != user && e.isAlive()
                && e.isPickable() && !e.isSpectator() && !(living instanceof StandEntity stand && stand.getUser() == user);
    }

    private static ActionTarget along(LivingEntity user, double reach) {
        return HitResultUtil.clip(user.getEyePosition(), user.getLookAngle(), reach,
                reach, user.level(), eligible(user), user, 0, true);
    }
}
