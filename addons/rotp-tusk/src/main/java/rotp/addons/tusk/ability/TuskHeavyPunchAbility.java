package rotp.addons.tusk.ability;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInstance;

public final class TuskHeavyPunchAbility extends StandEntityHeavyPunchAbility {
    public TuskHeavyPunchAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        resolveLevelToUnlock(3);
        setPlaysVoiceLineOnSneak();
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    @Override
    public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> context) {
        return TuskAddon.isTuskUser(user);
    }

    @Override
    public boolean canBeUsedInStoppedTime(Power<?> context) {
        return context != null && TuskTimeStop.powered(context.getUser());
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser())
                ? super.checkSpecificConditions(power) : ConditionCheck.NEGATIVE;
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity stand) {
        super.initActionFromConfig(action, level, user, stand);
        if (!level.isClientSide() && user != null) {
            sayShout(user, TuskAddon.JOHNNY_HEAVY_ATTACK);
        }
    }
}
