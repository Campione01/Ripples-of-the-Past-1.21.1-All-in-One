package rotp.addons.softandwet.ability;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.softandwet.SoftAndWetClips;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class SoftAndWetFinisherAbility extends StandEntityHeavyPunchAbility {
    public SoftAndWetFinisherAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        createActionObj = SoftAndWetFinisher::new;
        useAbilityTypeResourceNamespace();
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return SoftAndWetClips.forAbility("encasement_strike");
    }

    public static final class SoftAndWetFinisher extends StandEntityHeavyPunch {
        public SoftAndWetFinisher(EntityActionType ability) {
            super(ability);
        }

        @Override
        protected void afterHeavyPunchHit(StandEntity stand, LivingEntity target,
                DamageSource source, float damage, boolean hurt) {
            super.afterHeavyPunchHit(stand, target, source, damage, hurt);
            if (hurt && target.isAlive() && stand.getUser() != null) {
                Encasement.encaseHostile(stand.getUser(), target);
            }
        }
    }
}
