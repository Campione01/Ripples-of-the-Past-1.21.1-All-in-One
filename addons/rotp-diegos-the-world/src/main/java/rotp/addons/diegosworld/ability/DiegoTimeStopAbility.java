package rotp.addons.diegosworld.ability;

import java.util.Locale;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.impl.stands.theworld.TimeStopAbility;

import net.minecraft.network.chat.Component;

/**
 * Diego takes half of The World's charge at the same Resolve. The shared time stop still handles release and double press.
 */
public final class DiegoTimeStopAbility extends TimeStopAbility {
    public DiegoTimeStopAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
    }

    @Override
    protected int getRequiredResolveLevelToUnlock(
            Power<?> context) {
        return 1;
    }

    @Override
    protected boolean shortensChargeAtResolveFour(StandPower power) {
        return true;
    }

    @Override
    protected float chargeDurationMultiplier() {
        return 0.5F;
    }

    @Override
    public Component getName(Power<?> context) {
        StandPower power = PowerClass.STAND.cast(context);
        float seconds =
                TimeStopLearning.getTimeStopTicks(power) / 20.0F;
        return Component.translatable(
                "rotp_theworld.ability.time_stop",
                String.format(Locale.ROOT, "%.2f", seconds));
    }
}
