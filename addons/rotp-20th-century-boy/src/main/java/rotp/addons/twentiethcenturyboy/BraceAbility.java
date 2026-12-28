package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;

final class BraceAbility extends Ability {
    private static final TagKey<Item> DETONATORS = TagKey.create(Registries.ITEM, id("detonators"));

    BraceAbility(AbilityType<BraceAbility> type, AbilityId key) {
        super(type, key);
    }

    static ConditionCheck refuse(String reason) {
        return ConditionCheck.createNegative(Component.translatable(MOD_ID + ".condition." + reason));
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        LivingEntity user = context.getUser();
        if (groundBanned(user) || fixedByWrite(user)) {
            return refuse("overwritten");
        }
        if (releaseTicks(user) > 0) {
            return refuse("recovering");
        }
        if (DEFENSE.equals(name())) {
            ItemStack hand = user.getMainHandItem();
            return ConditionCheck.noMessage(worn(user) || hand.isEmpty() || hand.is(DETONATORS));
        }
        if (!defending(user)) {
            return refuse("brace_first");
        }
        return anchored(user) ? refuse("anchored") : checkPerformerStun(context);
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
            float clickHoldResolveTime, BufferingState result) {
        if (level.isClientSide()) {
            result.isActionSuccess = true;
            return ANCHOR.equals(name()) ? ignored -> {} : null;
        }
        StandPower power = StandPower.get(user);
        if (!checkSpecificConditions(power).isPositive()) {
            return null;
        }
        if (ANCHOR.equals(name())) {
            DefenseState state = DefenseState.find(user);
            state.anchorDue = level.getGameTime() + 40;
            state.hold = ignored -> state.hold = null;
            result.isActionSuccess = true;
            return state.hold;
        }
        boolean wasOut = power.isSummoned();
        power.getPowerType().onUserSummonCommand(user, power);
        result.isActionSuccess = power.isSummoned() != wasOut;
        return null;
    }
}
