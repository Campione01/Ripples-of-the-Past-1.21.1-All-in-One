package rotp.addons.tusk.ability;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.HeavyPunchExplosion;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

public final class TuskNailImpactAbility extends StandEntityAbility {
    static final int PERFORM_TICKS = 3;
    static final int RECOVERY_TICKS = 4;
    static final ActionAnimIdentifier ANIMATION = ActionAnimIdentifier.getOrCreate("tusk_nail_impact", false);

    public TuskNailImpactAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, ImpactAction::new);
        setDefaultPhaseLength(ActionPhase.WINDUP, 10);
        setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM_TICKS);
        setDefaultPhaseLength(ActionPhase.RECOVERY, RECOVERY_TICKS);
    }

    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ANIMATION;
    }

    @Override
    protected boolean keepsTaskTargetType(StandEntity stand, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.ENTITY;
    }

    static void perform(EntityActionInstance action, StandEntity stand, ActionTarget target) {
        if (!(stand.level() instanceof ServerLevel level)
                || !(target.getMainEntity() instanceof LivingEntity victim) || !victim.isAlive()) {
            return;
        }
        Vec3 soundPosition = target.getCenterPos();
        DamageSource source = makePunchDamageSource(action, stand, victim);
        DamageSourceModified modified = (DamageSourceModified) source;
        modified.jojo_ripples$modifyKnockback(0.2F, 1.0F);
        modified.jojo_ripples$setStandInvulTicks(0);
        float damage = DamageUtil.addArmorPiercing(1.0F, 1.0F, victim, source);
        Entity hitEntity = TuskMultipartTargets.dragonHeadOrFirstBodyPart(victim);
        if (!EntityActionInstance.standEntityAttack(stand, hitEntity, source, damage)) {
            return;
        }

        StandUtil.broadcastSound(level, soundPosition, TuskAddon.TUSK_PUNCH_HEAVY,
                true, stand.getUserPower(), stand.getSoundSource(), 1, 1);
        LivingEntity user = stand.getUser();
        if (user != null) {
            TuskState state = TuskAddon.state(user);
            Entity projection = state != null && state.holes().active() ? state.holes().projection() : null;
            level.playSound(null, projection != null ? projection : user,
                    TuskAddon.JOHNNY_BURST.get(), SoundSource.VOICE, 1.0F, 1.0F);
        }
        groundShockwave(level, stand, victim);
        TuskEntity tusk = stand instanceof TuskEntity entity ? entity : null;
        if (tusk == null || !tusk.nailSpinAppliedEarly(victim)) {
            InfiniteSpinEffect.applyNail(victim, user, tusk != null && tusk.nailCarrierGolden());
        }
        TuskParticleEmitter.sendImpact(level, impactParticle(level), stand, victim.getRandomX(1.0),
                victim.getY() + victim.getBbHeight() * (0.65 + level.random.nextDouble() * 0.33),
                victim.getRandomZ(1.0));
    }

    static DamageSource makePunchDamageSource(EntityActionInstance action, StandEntity stand, LivingEntity victim) {
        if (victim instanceof EnderDragon) {
            // The dragon accepts this damage type when the Stand's user is the attacking player.
            DamageSource source = DamageUtil.make(stand.level(), ModDamageTypes.STAND_ATTACK, stand, stand.getUser());
            ((DamageSourceModified) source).jojo_ripples$setStandPower(stand.getUserPower());
            return source;
        }
        return action.makePunchDamageSource();
    }

    static SimpleParticleType impactParticle(ServerLevel level) {
        return switch (level.random.nextInt(3)) {
            case 0 -> TuskAddon.GOLD_IMPACT_A.get();
            case 1 -> TuskAddon.GOLD_IMPACT_B.get();
            default -> TuskAddon.GOLD_IMPACT_C.get();
        };
    }

    private static void groundShockwave(ServerLevel level, StandEntity stand, LivingEntity target) {
        DamageSource source = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_EXPLOSION), stand);
        ((DamageSourceModified) source).jojo_ripples$setStandPower(stand.getUserPower());
        Vec3 pos = target.position();
        CustomExplosion.explode(new HeavyPunchExplosion(level, stand,
                new ActionTarget(target.blockPosition().below(), Direction.UP), new Vec3(0, -1, 0), source,
                pos.x, pos.y, pos.z, StandEntityHeavyPunchAbility.calcExplosionRadius(stand), false,
                JojoModUtil.breakingBlocksEnabled(level, stand)
                        ? Explosion.BlockInteraction.DESTROY : Explosion.BlockInteraction.KEEP)
                .aoeDamage(StandEntityHeavyPunchAbility.calcExplosionDamage(stand))
                .createBlockShards(stand.getAttackDamage(), stand.getPrecision())
                .entityNoDamage(target));
    }

    private static final class ImpactAction extends EntityActionInstance {
        private ImpactAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (performer instanceof StandEntity stand) {
                perform(this, stand, getTaskTarget(stand.level()));
            }
        }
    }
}
