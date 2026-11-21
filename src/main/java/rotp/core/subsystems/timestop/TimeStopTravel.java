package rotp.core.subsystems.timestop;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.TimeUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import rotp.core.JojoModConfig;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState.Instance;

public final class TimeStopTravel {
    public static final double VERTICAL_SPEED = 0.25;

    private TimeStopTravel() {}

    private static @Nullable Instance noGravityStop(LivingEntity actor) {
        if (actor.isPassenger() || actor instanceof Player player && player.getAbilities().flying) {
            return null;
        }
        Instance stop = TimeStopState.getMovementStop(actor);
        return stop != null && JojoModConfig.getCommonConfigInstance(actor.level().isClientSide()).ownerMovementMode.get()
                == JojoModConfig.TimeStopMovementMode.NO_GRAVITY ? stop : null;
    }

    public static boolean gravityOff(LivingEntity actor) {
        return noGravityStop(actor) != null;
    }

    // Elytra steering, swimming and ladder contact still use their own controls, with gravity removed.
    public static boolean canHover(LivingEntity actor) {
        return !actor.onGround() && usesOrdinaryAirTravel(actor);
    }

    public static boolean usesOrdinaryAirTravel(LivingEntity actor) {
        return !actor.isFallFlying() && !actor.onClimbable()
                && !actor.isInWater() && !actor.isInLava()
                && !actor.isInFluidType(actor.level().getFluidState(actor.blockPosition()));
    }

    public static @Nullable MovePermit beginMove(ServerPlayer actor) {
        Instance stop = noGravityStop(actor);
        if (stop == null) {
            return null;
        }
        ServerLevel level = actor.serverLevel();
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        return new MovePermit(actor, level, level.getGameTime(), state.getMovementSegmentToken(stop));
    }

    /** A server-only exception for the vanilla floating probe in this movement packet. */
    public record MovePermit(ServerPlayer actor, ServerLevel level, long tick, long segment) {
        public boolean appliesTo(ServerPlayer player) {
            if (actor != player || player.level() != level || level.getGameTime() != tick || segment == 0) {
                return false;
            }
            Instance stop = noGravityStop(player);
            return stop != null && level.getData(ModDataAttachmentTypes.TIME_STOP.get()).getMovementSegmentToken(stop) == segment;
        }
    }

    public interface LandingCollisionAccess {
        Vec3 jojo_ripples$probeLandingCollision(Vec3 request);
    }

    /** Accesses the same power used by native jumpFromGround, including block and effect modifiers. */
    public interface JumpPowerAccess {
        float jojo_ripples$groundJumpPower();
    }

    public record AirMoveCost(double horizontalSteps, double verticalSteps) {}

    /** A connection's accepted movement, measured in fractions of ordinary client prediction steps. */
    public static final class AirMovementBudget {
        private static final long PREDICTION_STEP_NANOS = TimeUtil.NANOSECONDS_PER_SECOND / 20;
        private static final double MAX_PREDICTION_STEPS = 2.0;
        private static final double STEP_EPSILON = 1.0E-5;
        private static final float AIR_DRAG = 0.91F;

        private @Nullable MovePermit lastPermit;
        private long lastRefillNanos;
        private double horizontalCredit;
        private double verticalCredit;
        private double horizontalSpentThisTick;
        private double verticalSpentThisTick;
        private double airHorizontalStep;
        private double speed;
        private double initialMomentum;

        private void refresh(MovePermit permit, Direction gravity) {
            long now = Util.getNanos();
            boolean newActorOrLevel = lastPermit == null || lastPermit.actor() != permit.actor()
                    || lastPermit.level() != permit.level();
            if (newActorOrLevel) {
                horizontalCredit = MAX_PREDICTION_STEPS;
                verticalCredit = MAX_PREDICTION_STEPS;
            }
            else {
                // Wall time follows the client's prediction cadence even when server ticks take longer.
                double elapsedSteps = (now - lastRefillNanos) / (double) PREDICTION_STEP_NANOS;
                horizontalCredit = Math.min(MAX_PREDICTION_STEPS, horizontalCredit + elapsedSteps);
                verticalCredit = Math.min(MAX_PREDICTION_STEPS, verticalCredit + elapsedSteps);
            }
            lastRefillNanos = now;

            if (newActorOrLevel || lastPermit.tick() != permit.tick()) {
                horizontalSpentThisTick = 0;
                verticalSpentThisTick = 0;
                // Anchor momentum before native packet handling can change it within this tick.
                ServerPlayer actor = permit.actor();
                speed = Math.max(actor.getSpeed(), actor.getAttributeValue(Attributes.MOVEMENT_SPEED));
                initialMomentum = DirectionalGravityTransforms.toLocal(gravity, actor.getDeltaMovement()).horizontalDistance();
                double input = Math.max(actor.isSprinting() ? 0.026 : 0.02, speed * 0.25);
                airHorizontalStep = Math.max(input / (1.0 - AIR_DRAG), initialMomentum + input);
            }
            // A different covering segment can change permission but does not refill this player's budget.
            lastPermit = permit;
        }

        public AirMoveCost cost(MovePermit permit, Direction gravity, Vec3 localMove, boolean startsSupported, boolean takingOff) {
            refresh(permit, gravity);
            ServerPlayer actor = permit.actor();
            double horizontalStep = airHorizontalStep;
            if (startsSupported) {
                BlockPos surface = actor.getBlockPosBelowThatAffectsMyMovement();
                float friction = actor.level().getBlockState(surface).getFriction(actor.level(), surface, actor);
                // The departure step still uses native ground acceleration and may include a sprint jump.
                double groundInput = speed * (0.21600002F / (friction * friction * friction));
                double groundStep = Math.max(groundInput / (1.0 - AIR_DRAG * friction), initialMomentum + groundInput);
                horizontalStep = Math.max(horizontalStep, groundStep);
                if (takingOff && actor.isSprinting()) {
                    horizontalStep += 0.2;
                }
            }
            double verticalStep = takingOff
                    ? Math.max(VERTICAL_SPEED, ((JumpPowerAccess) actor).jojo_ripples$groundJumpPower()) : VERTICAL_SPEED;
            return new AirMoveCost(localMove.horizontalDistance() / horizontalStep, Math.abs(localMove.y) / verticalStep);
        }

        public boolean allows(AirMoveCost move) {
            return move.horizontalSteps() <= 1.0 + STEP_EPSILON && move.verticalSteps() <= 1.0 + STEP_EPSILON
                    && move.horizontalSteps() <= horizontalCredit + STEP_EPSILON
                    && move.verticalSteps() <= verticalCredit + STEP_EPSILON
                    && horizontalSpentThisTick + move.horizontalSteps() <= MAX_PREDICTION_STEPS + STEP_EPSILON
                    && verticalSpentThisTick + move.verticalSteps() <= MAX_PREDICTION_STEPS + STEP_EPSILON;
        }

        public void accept(AirMoveCost move) {
            horizontalCredit -= move.horizontalSteps();
            verticalCredit -= move.verticalSteps();
            horizontalSpentThisTick += move.horizontalSteps();
            verticalSpentThisTick += move.verticalSteps();
        }
    }
}
