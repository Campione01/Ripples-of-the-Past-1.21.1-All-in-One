package rotp.addons.softandwet.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPopTargeting;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTargetRange;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

public final class RemoteBubbleAbility extends Ability {
    private final Move move;

    public RemoteBubbleAbility(AbilityType<?> type, AbilityId id, Move move) {
        super(type, id);
        this.move = move;
        useAbilityTypeResourceNamespace();
        resolveLevelToUnlock(move.resolve);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    @Override
    public boolean endsOtherHoldOnPress() {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        return context instanceof StandPower power && SoftAndWetAddon.hasSoftAndWet(power.getUser())
                && (!move.summoned || power.isSummoned()) ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf extra,
            InputMethod method, float time, BufferingState buffering) {
        if (move == Move.PLUNDER_WHEEL) {
            buffering.isActionSuccess = true;
            return null;
        }
        if (!(level instanceof ServerLevel server) || !(getUserPower(user) instanceof StandPower power)
                || !checkConditions(power).isPositive()) {
            return null;
        }
        if (move == Move.BUBBLE_POP_ONE) {
            if (method != InputMethod.HOLD) {
                return null;
            }
            buffering.isActionSuccess = true;
            return this::releasePrecisePop;
        }
        if (method != InputMethod.CLICK) {
            return null;
        }
        switch (move) {
            case BUBBLE_POP -> {
                BubbleVolleyAbility.owned(server, user.getUUID()).forEach(PlunderBubbleEntity::pop);
                Shooting.bubbles(user).forEach(bubble -> bubble.pop(user));
            }
            case BUBBLE_RECALL -> {
                BubbleVolleyAbility.owned(server, user.getUUID()).stream()
                        .filter(PlunderBubbleEntity::isCarrying).forEach(PlunderBubbleEntity::recall);
                Shooting.bubbles(user).forEach(bubble -> bubble.recall(user));
            }
            case BUBBLE_LADDER_CLEAR -> BubbleLadders.clearOwned(user);
            default -> { return null; }
        }
        if (move.cooldown > 0) {
            power.setAbilityCooldown(name(), move.cooldown);
        }
        buffering.isActionSuccess = true;
        return null;
    }

    private void releasePrecisePop(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive()
                || !(getUserPower(user) instanceof StandPower power)
                || !checkConditions(power).isPositive()) {
            return;
        }
        LivingEntity looker = ActionTargetRange.standLooker(user);
        var target = SoftAndWetPopTargeting.pick(
                looker.getEyePosition(), looker.getLookAngle(), SoftAndWetPopTargeting.candidates(user),
                SoftAndWetPopTargeting.range(user));
        Entity entity = target.isPresent() ? level.getEntity(target.get().entityId()) : null;
        if (entity == null || !user.getUUID().equals(SoftAndWetPopTargeting.ownerOf(entity))) {
            return;
        }
        switch (entity) {
            case PlunderBubbleEntity bubble -> bubble.pop();
            case CombatBubbleEntity bubble -> bubble.pop(user);
            case EncasementBubbleEntity bubble -> bubble.pop();
            default -> { return; }
        }
        power.setAbilityCooldown(name(), BUBBLE_POP_ONE_COOLDOWN);
    }

    public enum Move {
        // only a choice: it needs no Stand and calls none
        PLUNDER_WHEEL(-1, 0, false),
        BUBBLE_POP(-1, BUBBLE_POP_COOLDOWN, false),
        BUBBLE_POP_ONE(-1, BUBBLE_POP_ONE_COOLDOWN, false),
        BUBBLE_RECALL(-1, BUBBLE_RECALL_COOLDOWN, false),
        BUBBLE_LADDER_CLEAR(1, 0, true);

        private final int resolve;
        private final int cooldown;
        private final boolean summoned;

        Move(int resolve, int cooldown, boolean summoned) {
            this.resolve = resolve;
            this.cooldown = cooldown;
            this.summoned = summoned;
        }
    }
}
