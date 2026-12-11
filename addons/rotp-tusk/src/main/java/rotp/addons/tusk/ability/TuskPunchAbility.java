package rotp.addons.tusk.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;

public final class TuskPunchAbility extends StandEntityPunchAbility {
    public TuskPunchAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        resolveLevelToUnlock(3);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isTuskUser(power.getUser())
                && (TuskAddon.act(power.getUser()) < TuskAddon.ACT_4 || super.isAbilityAvailable(power));
    }

    @Override
    public Ability replaceWithSubAbility(Power<?> power, AvailableAbilities abilities) {
        if (TuskAddon.isTuskUser(power.getUser()) && TuskAddon.act(power.getUser()) < TuskAddon.ACT_4) {
            Ability replacement = abilities.getContextVariation("tusk_nail_scratch");
            return replacement != null ? replacement : this;
        }
        return super.replaceWithSubAbility(power, abilities);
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
}
