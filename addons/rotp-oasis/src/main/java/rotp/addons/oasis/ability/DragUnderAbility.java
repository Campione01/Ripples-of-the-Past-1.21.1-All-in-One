package rotp.addons.oasis.ability;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.SoftGround;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.subsystems.target.ActionTarget;

/**
 * He dives, takes somebody by the ankles, drags them under, beats them with his elbows against the ground round them, and drives
 * them out of it again on a block that has gone hard. Whom the ground does not take is beaten where they stand.
 */
public final class DragUnderAbility extends ChargedOasisAbility {
    public DragUnderAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, DragUnder::new, OasisSpec.CHARGE_TICKS, OasisSpec.DRAG_TICKS, 0,
                OasisSpec.DRAG_STAMINA, OasisSpec.DRAG_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkWearer(OasisControllerEntity stand, LivingEntity wearer) {
        return ConditionCheck.noMessage(SoftGround.underFoot(wearer.level(), wearer, pos -> false) != null);
    }

    /** The move while it runs. All its times count from the moment it went off. */
    public static final class DragUnder extends Charged {
        @Nullable private LivingEntity caught;
        private boolean under;
        private boolean driven;
        private int punches;
        private Vec3 surface = Vec3.ZERO;
        /** From the caught one to where he was. */
        private Vec3 aside = Vec3.ZERO;
        private double depth;
        private BooleanSupplier onCaught = () -> false;
        private BooleanSupplier onHimself = () -> false;

        DragUnder(EntityActionType ability) {
            super(ability);
        }

        // It has no recovery, and the core would let any click take its place.
        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return false;
        }

        @Override
        protected boolean findsItsTarget(OasisControllerEntity stand, LivingEntity wearer) {
            ActionTarget aim = StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY, false);
            caught = aim.getMainEntity() instanceof LivingEntity body && body.getBoundingBox()
                    .distanceToSqr(wearer.getEyePosition()) <= OasisSpec.REACH_BLOCKS * OasisSpec.REACH_BLOCKS ? body : null;
            return caught != null;
        }

        @Override
        protected void goOff(OasisControllerEntity stand, LivingEntity wearer) {
            LivingEntity body = caught;
            double top = SunkenBodies.softSurface(wearer, body);
            under = !Double.isNaN(top) && SunkenBodies.canTakeDown(stand, wearer, body) && !SunkenBodies.isHeld(wearer);
            stand.setDragsUnder(under);
            if (!under) {
                return;
            }
            surface = new Vec3(body.getX(), top, body.getZ());
            Vec3 flat = wearer.position().subtract(body.position()).multiply(1, 0, 1);
            aside = flat.lengthSqr() < 1.0E-4 ? new Vec3(OasisSpec.DRAG_ASIDE_BLOCKS, 0, 0) : flat.normalize().scale(OasisSpec.DRAG_ASIDE_BLOCKS);
            depth = Math.max(OasisSpec.DRAG_DEPTH_BLOCKS, body.getBbHeight() + OasisSpec.GRAB_UNDER_BLOCKS);
            // First the hands, which know the land that stays hard, then his own round of soft ground ends.
            // Under a thin floor both hang in the storey below; let go, they come back to the surface all the same.
            onCaught = () -> goesOn(stand) && !driven;
            onHimself = () -> goesOn(stand);
            SunkenBodies.hold(body, wearer, onCaught, surface);
            SunkenBodies.hold(wearer, wearer, onHimself, surface.add(aside));
            stand.harden();
        }

        private boolean goesOn(OasisControllerEntity stand) {
            return !isOver() && getPhase() == ActionPhase.PERFORM && caught != null && stand.isWorn();
        }

        /** What hits him hard enough before the caught one is under has him let go. */
        public void onWearerHurt(float amount) {
            if (caught != null && getPhase() == ActionPhase.PERFORM && getPhaseTick() < OasisSpec.DRAG_UNDER_TICK
                    && amount >= OasisSpec.DRAG_BROKEN_BY_DAMAGE) {
                forceStop();
            }
        }

        @Override
        public void actionTick() {
            LivingEntity body = caught;
            LivingEntity wearer = getPowerUser();
            if (!(level() instanceof ServerLevel level) || getPhase() != ActionPhase.PERFORM || body == null) {
                return;
            }
            boolean far = !under && wearer != null
                    && body.getBoundingBox().distanceToSqr(wearer.getEyePosition()) > OasisSpec.ELBOW_REACH_BLOCKS * OasisSpec.ELBOW_REACH_BLOCKS;
            if (wearer == null || !wearer.isAlive() || wearer.level() != level || !(getPerformer() instanceof OasisControllerEntity stand)
                    || !stand.isWorn() || far || !driven && (!body.isAlive() || body.level() != level)) {
                forceStop();
                return;
            }
            int tick = (int) getPhaseTick();
            if (under) {
                move(body, wearer, tick);
            }
            if (under && tick == OasisSpec.DRAG_UNDER_TICK) {
                hurt(stand, body, OasisSpec.DRAG_UNDER_DAMAGE);
            }
            int due = tick <= OasisSpec.DRAG_UNDER_TICK ? 0 : Math.min(OasisSpec.DRAG_PUNCHES,
                    (tick - OasisSpec.DRAG_UNDER_TICK) * OasisSpec.DRAG_PUNCHES / (OasisSpec.DRAG_BEATEN_TICK - OasisSpec.DRAG_UNDER_TICK));
            if (punches < due) {
                punches = due;
                hurt(stand, body, OasisSpec.DRAG_PUNCH_DAMAGE);
                level.playSound(null, body.getX(), body.getY(), body.getZ(), OasisAddon.ELBOW.get(), stand.getSoundSource(), 0.8F, 1);
            }
            if (!driven && tick >= OasisSpec.DRAG_DRIVEN_TICK && body.isAlive()) {
                driven = true;
                level.playSound(null, surface.x, surface.y, surface.z, OasisAddon.SHOCK.get(), stand.getSoundSource(), 1, 1);
                level.playSound(null, surface.x, surface.y, surface.z, OasisAddon.SHOCK_GROUND.get(), stand.getSoundSource(), 1, 1);
                hurt(stand, body, OasisSpec.DRAG_DRIVEN_DAMAGE);
                if (under && body.isAlive() && SunkenBodies.letGo(body, onCaught)) {
                    body.setDeltaMovement(0, OasisSpec.DRAG_DRIVEN_BLOCKS_PER_TICK, 0);
                    body.hurtMarked = true;
                    // The way back down is a part of the blow.
                    body.fallDistance = -OasisSpec.DRAG_FALL_FORGIVEN_BLOCKS;
                }
            }
        }

        private void move(LivingEntity body, LivingEntity wearer, int tick) {
            int fallTicks = OasisSpec.DRAG_UNDER_TICK - OasisSpec.DRAG_DIVED_TICK;
            double down;
            Vec3 besides = aside;
            if (tick < OasisSpec.DRAG_UNDER_TICK) {
                // With his hands at their ankles, all the way.
                besides = aside.normalize().scale(OasisSpec.DRAG_GRIP_ASIDE_BLOCKS);
                down = Mth.clampedLerp(OasisSpec.DRAG_DIVE_BLOCKS, depth + OasisSpec.DRAG_PULL_BLOCKS,
                        (double) (tick - OasisSpec.DRAG_DIVED_TICK) / fallTicks);
            }
            else if (tick >= OasisSpec.DRAG_DRIVEN_TICK) {
                down = 0;
            }
            else if (tick >= OasisSpec.DRAG_BEATEN_TICK) {
                down = depth + OasisSpec.DRAG_BELOW_BLOCKS;
                besides = Vec3.ZERO;
            }
            else {
                down = depth;
            }
            SunkenBodies.takeTo(wearer, onHimself, surface.add(besides).add(0, -down, 0), OasisSpec.SWIM_BLOCKS_PER_TICK);
            if (driven || tick < OasisSpec.DRAG_DIVED_TICK) {
                return;
            }
            // He is knocked to and fro by each fist.
            double shaken = tick > OasisSpec.DRAG_UNDER_TICK && tick <= OasisSpec.DRAG_BEATEN_TICK
                    ? (punches % 2 == 0 ? OasisSpec.DRAG_SHAKEN_BLOCKS : -OasisSpec.DRAG_SHAKEN_BLOCKS) : 0;
            Vec3 across = new Vec3(-aside.z, 0, aside.x).normalize().scale(shaken);
            SunkenBodies.takeTo(body, onCaught, surface.add(across).add(0, -depth, 0),
                    depth / fallTicks);
        }

        private void hurt(OasisControllerEntity stand, LivingEntity body, float amount) {
            DamageSource source = makePunchDamageSource();
            ((DamageSourceModified) source).jojo_ripples$modifyKnockback(0, 0);
            standEntityAttack(stand, body, source, amount);
        }
    }
}
