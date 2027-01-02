package rotp.addons.whitealbum.ability;

import javax.annotation.Nullable;

import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * 1.16 wa_punch (WhiteAlbumPunch.punchPerform): a landed hit on a living
 * target also calls knockback(2.0, user - target), shoving it away.
 */
public final class WhiteAlbumPunchAbility
        extends StandEntityPunchAbility {
    public static final double KNOCKBACK_STRENGTH = 2.0D;

    public WhiteAlbumPunchAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, WhiteAlbumPunch::new);
        // a worn suit has no arms that come without it: no arms' mode
        standArmsForm(AutoSummonMode.DISABLED);
    }

    public static final class WhiteAlbumPunch
            extends StandEntityPunch {
        public WhiteAlbumPunch(EntityActionType ability) {
            super(ability);
        }

        // 1.16 wa_punch swingHand(), no hold: the press that went off swung
        // the user's main arm (InputHandler.actionSwingsHand), whichever hand
        // the hidden controller strikes with.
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

        // The core chooses its impact sound before hitBlock. A block gets only the user's cue.
        @Override
        @Nullable
        protected Holder<SoundEvent> getPunchImpactSound(ActionTarget target) {
            return target.getType() == ActionTarget.TargetType.BLOCK ? null : super.getPunchImpactSound(target);
        }

        @Override
        protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {
            super.hitBlock(target, level, stand);
            LivingEntity user = getPowerUser();
            if (user != null) {
                level.playSound(null, user.getX(), user.getY(), user.getZ(),
                        ModSoundEvents.HAMON_SYO_PUNCH.get(), user.getSoundSource(), 1.5F, 1.2F);
            }
        }

        // Core light punch hit plus the 1.16 knockback on a landed hit.
        // 1.16 punchPerform hurt the target directly, so the Stand damage
        // multiplier never scaled it, and played its sound only on a hit.
        @Override
        protected void hitEntity(
                ActionTarget target, Level level, StandEntity stand) {
            if (!(target.getMainEntity() instanceof LivingEntity targetLiving)) {
                impactSoundDue = false;
                return;
            }
            float damage = StandStatFormulas.getLightAttackDamage(
                    stand.getAttackDamage());
            DamageSource source = fixedDamageSource();
            ((DamageSourceModified) source)
                    .jojo_ripples$modifyKnockback(
                            stand.guardCounter(), 1.0F);
            boolean hurt = standEntityAttack(
                    stand, target.getEntity(), source, damage);
            impactSoundDue = hurt;
            if (hurt) {
                stand.addFinisherMeter(0.1F);
                knockBackFromUser(stand, targetLiving);
            }
        }

        private DamageSource fixedDamageSource() {
            DamageSource source = makePunchDamageSource();
            ((DamageSourceModified) source)
                    .jojo_ripples$setFixedDamage(true);
            return source;
        }
    }

    // 1.16 knockback(2.0f, user.x - target.x, user.z - target.z)
    static void knockBackFromUser(
            StandEntity stand, LivingEntity target) {
        LivingEntity user = stand.getUser();
        Entity from = user != null ? user : stand;
        target.knockback(
                KNOCKBACK_STRENGTH,
                from.getX() - target.getX(),
                from.getZ() - target.getZ());
        target.hurtMarked = true;
    }
}
