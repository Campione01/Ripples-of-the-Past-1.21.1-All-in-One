package rotp.addons.tusk.ability;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

public final class TuskMountedHeavyAbility extends StandEntityHeavyPunchAbility {
    public static final String NAME = "tusk_mounted_heavy";
    public static final int FIRST_WINDUP_TICKS = 2;
    public static final int FINAL_WINDUP_TICKS = 3;
    private static final ActionAnimIdentifier ANIM = ActionAnimIdentifier.getOrCreate(NAME, false);

    public TuskMountedHeavyAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        this.createActionObj = MountedHeavyAction::new;
        heavyPunchImpactSound(TuskAddon.TUSK_PUNCH_HEAVY);
        setDefaultPhaseLength(ActionPhase.WINDUP, FINAL_WINDUP_TICKS);
        setDefaultPhaseLength(ActionPhase.PERFORM, 3);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 6);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        if (performer instanceof TuskEntity stand) {
            action.phasesLength.put(ActionPhase.WINDUP,
                    stand.getNailPhase() == 10 ? FIRST_WINDUP_TICKS : FINAL_WINDUP_TICKS);
            action.phasesLength.put(ActionPhase.RECOVERY, 6);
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

    public static float shockwaveDamage(StandEntity stand) {
        return calcExplosionDamage(stand) * 3.0F;
    }

    public static final class MountedHeavyAction extends StandEntityHeavyPunch {
        private MountedHeavyAction(EntityActionType ability) {
            super(ability);
            playedStandCrySound = true;
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            // The mounted controller sets placement and the kept target.
        }

        @Override
        protected boolean usesHeavyFinisherSetup() {
            return false;
        }

        @Override
        public void actionPerformStart() {
            // The mounted controller strikes at the selected phase age.
        }

        public void strike(TuskEntity stand, LivingEntity target, boolean finish) {
            if (!(stand.level() instanceof ServerLevel level) || !target.isAlive()) {
                return;
            }

            DamageSource source = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), stand,
                    stand.getUser());
            DamageSourceModified modified = (DamageSourceModified) source;
            modified.jojo_ripples$setStandPower(stand.getUserPower());
            modified.jojo_ripples$modifyKnockback(0, 0);
            modified.jojo_ripples$setStandInvulTicks(0);

            // The core's Stand hit path bypasses the vanilla hurt cooldown.
            Vec3 soundPos = target.getBoundingBox().getCenter();
            Entity hitEntity = TuskMultipartTargets.dragonHeadOrFirstBodyPart(target);
            boolean hurt = standEntityAttack(stand, hitEntity, source,
                    StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage()));
            if (hurt) {
                EntityActionAbility.onHitByHeavyAttack(target);
                StandUtil.broadcastSound(level, soundPos, getHeavyPunchImpactSound(new ActionTarget(target)),
                        true, stand.getUserPower(), stand.getSoundSource(), 1, 1);
                if (finish) {
                    groundShockwave(level, stand, target, makeBlastDamageSource());
                }
            }
        }
    }

    private static void groundShockwave(ServerLevel world, TuskEntity stand, LivingEntity target, DamageSource source) {
        Vec3 pos = target.position();
        HeavyPunchExplosion explosion = new HeavyPunchExplosion(world, stand,
                new ActionTarget(target.blockPosition().below(), Direction.UP), new Vec3(0, -1, 0), source,
                pos.x, pos.y, pos.z, calcExplosionRadius(stand), false,
                JojoModUtil.breakingBlocksEnabled(world, stand) ? Explosion.BlockInteraction.DESTROY
                        : Explosion.BlockInteraction.KEEP) {
            @Override
            public void finalizeExplosion(boolean particles) {
                List<Vec3> tops = new ArrayList<>();
                if (particles) {
                    Set<BlockPos> blocks = new HashSet<>(getToBlow());
                    Vec3 center = center();
                    double size = radius();
                    for (BlockPos block : BlockPos.betweenClosed(
                            BlockPos.containing(center.subtract(size, size, size)),
                            new BlockPos(Mth.ceil(center.x + size), Mth.ceil(center.y + size), Mth.ceil(center.z + size)))) {
                        blocks.add(block.immutable());
                    }
                    for (BlockPos block : blocks) {
                        BlockState state = world.getBlockState(block);
                        if (!state.isAir()) {
                            VoxelShape shape = state.getShape(world, block);
                            double top = shape.isEmpty() ? 1.0 : shape.max(Direction.Axis.Y);
                            tops.add(new Vec3(block.getX() + 0.5, block.getY() + top + 0.1, block.getZ() + 0.5));
                        }
                    }
                }

                super.finalizeExplosion(particles);
                for (Vec3 top : tops) {
                    world.sendParticles(ParticleTypes.SWEEP_ATTACK, top.x, top.y, top.z, 1, 0, 0, 0, 0);
                }
            }
        };
        explosion.aoeDamage(shockwaveDamage(stand))
                .createBlockShards(stand.getAttackDamage(), stand.getPrecision())
                .entityNoDamage(target);
        CustomExplosion.explode(explosion);
    }
}
