package rotp.addons.yellowtemperance.ability;

import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;

import rotp.addons.yellowtemperance.effect.ErosionService;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public final class YellowTemperancePunchAbility
        extends StandEntityPunchAbility {
    public YellowTemperancePunchAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, YellowPunchAction::new);
        // a Stand worn on the body has no arms that come without it: no arms' mode
        standArmsForm(AutoSummonMode.DISABLED);
        // 1.16 yellow_temperance_punch was swingHand() without withUserPunch:
        // performing it reset the user's attack strength.
        setResetsAttackStrengthOnPerform();
    }

    public static final class YellowPunchAction
            extends StandEntityPunch {
        public YellowPunchAction(EntityActionType ability) {
            super(ability);
        }

        // 1.16 yellow_temperance_punch swingHand(), no hold: the press that
        // went off swung the user's main arm (InputHandler.actionSwingsHand),
        // whichever hand the hidden controller strikes with.
        @Override
        public void onActionSet(EntityActionInstance prevAction) {
            super.onActionSet(prevAction);
            LivingEntity user = getPowerUser();
            if (!level().isClientSide()
                    && !isRestoringInputLifecycle()
                    && user != null) {
                user.swing(InteractionHand.MAIN_HAND, true);
            }
        }

        // The donor's punchPerform only dispatched living hits, even on a block pick.
        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {}

        @Override
        protected Holder<SoundEvent> getPunchImpactSound(ActionTarget target) {
            return target.getMainEntity() instanceof LivingEntity ? super.getPunchImpactSound(target) : null;
        }

        @Override
        protected void hitEntity(
                ActionTarget target, Level level, StandEntity stand) {
            if (!(target.getMainEntity()
                    instanceof LivingEntity living)) {
                return;
            }
            // 1.16 punchPerform hurt the target directly, so the Stand
            // damage multiplier never scaled it, and sounded only on a hit.
            DamageSource source = makePunchDamageSource();
            ((DamageSourceModified) source)
                    .jojo_ripples$setFixedDamage(true);
            ((DamageSourceModified) source)
                    .jojo_ripples$modifyKnockback(
                            stand.guardCounter(), 1.0F);
            float damage = StandStatFormulas.getLightAttackDamage(
                    stand.getAttackDamage());
            boolean hurt = standEntityAttack(stand, target.getEntity(), source, damage);
            impactSoundDue = hurt;
            if (hurt) {
                stand.addFinisherMeter(0.1F);
                ErosionService.applyPunch(
                        living, getPowerUser());
            }
        }
    }
}
