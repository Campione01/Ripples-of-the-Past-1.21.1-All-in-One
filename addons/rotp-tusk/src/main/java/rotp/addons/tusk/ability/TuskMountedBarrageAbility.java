package rotp.addons.tusk.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.entity.TargetContact;
import rotp.core.client.ClientGlobals;
import rotp.core.client.sound.ClientsideSoundsHelper;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.network.s2c.TrBarrageHitSoundPacket;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;

public final class TuskMountedBarrageAbility extends StandEntityBarrageAbility {
    public static final String NAME = "tusk_mounted_barrage";
    public static final int ADVANCE_TICKS = 31;
    public static final int PRONE_TICKS = 34;
    private static final ActionAnimIdentifier ANIM = ActionAnimIdentifier.getOrCreate(NAME, true);

    public TuskMountedBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, MountedBarrageAction::new);
        barrageHitSound(TuskAddon.TUSK_PUNCH_LIGHT);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, PRONE_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        if (performer instanceof TuskEntity stand) {
            action.phasesLength.put(ActionPhase.PERFORM, stand.getNailPhase() == 9 ? ADVANCE_TICKS : PRONE_TICKS);
            action.phasesLength.put(ActionPhase.RECOVERY, 0);
        }
    }

    // Only the Mounted Assault controller starts it, as in the donor: no key of its own.
    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
        return target.getEntity() instanceof LivingEntity;
    }

    @Override
    public boolean keepsTaskTarget(StandEntity stand, ActionTarget target) {
        return target != null && target.resolveEntityId(stand.level()).getEntity() instanceof LivingEntity living
                && stand.canAttackEntity(living);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ANIM;
    }

    public static final class MountedBarrageAction extends StandEntityBarrage {
        private MountedBarrageAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            // The mounted controller sets placement and the kept target.
        }

        @Override
        public void updateStandOffset(StandEntity stand) {
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || !(getPerformer() instanceof TuskEntity stand)) {
                return;
            }

            Level level = stand.level();
            hitsThisTick = getHitsThisTick(level, stand);
            stand.setBarrageHitsThisTick(hitsThisTick);
            if (hitsThisTick == 0) {
                return;
            }
            if (level.isClientSide()) {
                if (ClientGlobals.canHearStand(stand)) {
                    level.playLocalSound(stand.getX(), stand.getEyeY(), stand.getZ(),
                            ClientsideSoundsHelper.withStandSkin(getBarrageSwingSound(), stand), stand.getSoundSource(),
                            getBarrageSwingVolume(stand), getBarrageSwingPitch(stand), false);
                }
            } else {
                stand.mountedBarrageTick(this);
            }
        }

        @Override
        public DamageSource makePunchDamageSource() {
            StandEntity stand = (StandEntity) getPerformer();
            DamageSource source = new DamageSource(DamageUtil.type(stand.level(), ModDamageTypes.STAND_ATTACK),
                    stand, stand.getUser());
            ((DamageSourceModified) source).jojo_ripples$setStandPower(stand.getUserPower());
            return source;
        }

        public boolean strike(TuskEntity stand, LivingEntity victim) {
            return strikeEntity(stand, TuskMultipartTargets.dragonHeadOrFirstBodyPart(victim));
        }

        public boolean strikeContact(TuskEntity stand, TargetContact hit) {
            return strikeEntity(stand, hit.contact());
        }

        private boolean strikeEntity(TuskEntity stand, Entity hitEntity) {
            DamageSource source = makeBarrageDamageSource();
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$modifyKnockback(0, 0);
            modified.jojo_ripples$setStandInvulTicks(0);

            // The core's Stand hit path bypasses the vanilla hurt cooldown.
            float damage = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision())
                    * hitsThisTick;
            boolean hurt = standEntityAttack(stand, hitEntity, source, damage);
            // The donor wraps each barrage hit in a plain punch carrying one finisher increment.
            stand.addFinisherMeter(0.005F);
            if (hurt || modified.jojo_ripples$barrageHitsCount() < hitsThisTick) {
                TrBarrageHitSoundPacket.send(stand, true, getBarrageHitSound(), hitEntity.getBoundingBox().getCenter());
            }
            if (hurt && stand.level() instanceof ServerLevel level) {
                var particle = switch (level.random.nextInt(3)) {
                    case 0 -> TuskAddon.GOLD_IMPACT_A.get();
                    case 1 -> TuskAddon.GOLD_IMPACT_B.get();
                    default -> TuskAddon.GOLD_IMPACT_C.get();
                };
                TuskParticleEmitter.sendImpact(level, particle, stand, hitEntity.getRandomX(0.5),
                        hitEntity.getY() + hitEntity.getBbHeight() * (0.5 + level.random.nextDouble() * 0.4),
                        hitEntity.getRandomZ(0.5));
            }
            return hurt;
        }

        public void miss(TuskEntity stand) {
            TrBarrageHitSoundPacket.send(stand, false, null, null);
        }
    }
}
