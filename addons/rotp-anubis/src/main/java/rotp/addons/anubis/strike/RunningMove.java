package rotp.addons.anubis.strike;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.StrikeResult;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.HeldFast;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser.Rotations;

/** One move while it runs. Where it stands every side knows; whom it cuts, what it takes and what follows only the server. */
final class RunningMove extends EntityActionInstance {
    private static final double DASH_BLOCKS_PER_TICK = 1;
    private static final double STEP_BLOCKS = 1;
    private static final double MOTION_LEFT_AFTER_DASH_SHARE = 0.2;
    private static final int RECOVERY_AFTER_A_MISS_TICKS = 10;
    /** So near a dash has reached its goal, as a share of the reach of its stroke. */
    private static final double DASH_CLOSE_ENOUGH_SHARE = 0.75;
    private static final int FLURRY_STROKE_TICKS = 3;
    private static final int FASTEST_FLURRY_STROKE_TICKS = 2;
    /** How far a Stand comes out in front of its user for a stroke. */
    private static final double STAND_NEAREST_BLOCKS = 0.5;
    private static final double STAND_FARTHEST_BLOCKS = 2;

    /**
     * A move somebody has asked for.
     *
     * @param wanted whom it is to cut; null for whomever the holder means when the blade comes
     */
    record Wish(Move move, @Nullable WantedRule wanted) {}

    private final Move move;
    private int step;
    private InteractionHand hand = InteractionHand.MAIN_HAND;
    /** The body does not do this of its own accord, so it must not come to harm by where it is taken. */
    private boolean ofAnotherMind;

    @Nullable
    private Grip grip;
    @Nullable
    private WantedRule wanted;
    @Nullable
    private Wish next;
    private boolean strikesOut;
    /** Whether their user steered the Stand that makes this when it began. */
    private boolean steered;
    private int flurryStrokeTicks = FLURRY_STROKE_TICKS;
    private float flurryTicks;
    private Vec3 drawStart;
    private Vec3 drawEnd;
    /** On a client, for the draw slash of a following Stand: whether its offset glides at other times. */
    @Nullable
    private Boolean glidesOtherwise;

    RunningMove(EntityActionType type, Move move) {
        super(type);
        this.move = move;
    }

    /** @param strikesOut for a guard: whether the blade comes up against a blow, and not only back to where it was */
    static RunningMove of(Wielder wielder, Wish wish, int step, boolean strikesOut) {
        Move move = wish.move();
        RunningMove running = MoveAction.of(move).createActionObj();
        running.step = step;
        running.hand = wielder.hand();
        running.ofAnotherMind = wish.wanted() != null;
        running.grip = wielder.grip();
        running.wanted = wish.wanted();
        running.strikesOut = strikesOut;
        running.steered = wielder.body() instanceof StandEntity stand && stand.isManuallyControlled();
        float strokesPerSecond = Vigor.profile(wielder).strokesPerSecond();
        Move.Timeline time = move.timeline(step);
        BladeInfusion infusion = BladeInfusions.runs(wielder.holder()) ? wielder.grip().infusion() : null;
        float haste = infusion != null && (move == Move.PHASING || move == Move.DRAW_SLASH) ? infusion.haste() : 1;
        int windup = haste == 1 ? Move.Timeline.paced(time.windUpTicks(), strokesPerSecond)
                : (int) (time.windUpTicks() * haste);
        running.phasesLength.put(ActionPhase.WINDUP, windup);
        running.phasesLength.put(ActionPhase.PERFORM, move == Move.DRAW_SLASH
                ? (int) Math.ceil(time.strokeTicks() * haste) : time.strokeTicks());
        running.phasesLength.put(ActionPhase.RECOVERY, Move.Timeline.paced(time.recoveryTicks(), strokesPerSecond));
        running.flurryStrokeTicks =
                Math.max(Move.Timeline.paced(FLURRY_STROKE_TICKS, strokesPerSecond), FASTEST_FLURRY_STROKE_TICKS);
        running.setStartingPhase();
        return running;
    }

    /** The move this body is in the middle of, or null. Both sides. */
    @Nullable
    static RunningMove of(LivingEntity body) {
        return LivingComponentAction.getCurEntityAction(body) instanceof RunningMove running && !running.isOver() ? running : null;
    }

    Move move() {
        return move;
    }

    int step() {
        return step;
    }

    InteractionHand hand() {
        return hand;
    }

    HumanoidArm arm() {
        HumanoidArm main = getPerformer().getMainArm();
        return hand == InteractionHand.MAIN_HAND ? main : main.getOpposite();
    }

    boolean strikesOut() {
        return strikesOut;
    }

    /** How long a flurry went on that is over; 0 before. Each side counts for itself. */
    float flurryTicks() {
        return flurryTicks;
    }

    boolean isOf(Grip other) {
        return grip == other;
    }

    // -- What follows ------------------------------------------------------------------------------------------------------

    /** What was asked for since it began and has not had its turn; of several presses only the last one counts. */
    @Nullable
    Wish next() {
        return next;
    }

    void setNext(@Nullable Wish wish) {
        next = wish;
    }

    // -- Life --------------------------------------------------------------------------------------------------------------

    boolean canContinue() {
        return wielder() != null && !ModStatusEffects.isStunned(getPerformer())
                && (move == Move.PHASING || !(getPerformer() instanceof StandEntity stand) || isStillTheirs(stand));
    }

    /** Whoever takes the Stand over, or lets go of it, has not asked for this: the button may still be down from before. */
    private boolean isStillTheirs(StandEntity stand) {
        if (move == Move.DRAW_SLASH) return BladeInfusions.runs(stand.getUser());
        return BladeMoves.isStrokeOfAStand(stand, move) && stand.isManuallyControlled() == steered;
    }

    @Nullable
    private Wielder wielder() {
        Wielder wielder = Wielders.of(getPerformer());
        return wielder != null && isOf(wielder.grip()) && wielder.body() == getPerformer() ? wielder : null;
    }

    @Override
    public void onActionSet(@Nullable EntityActionInstance before) {
        if (level().isClientSide()) {
            if (move == Move.DRAW_SLASH && getPerformer() instanceof StandEntity stand && stand.isFollowingUser()) {
                glidesOtherwise = stand.offsetFromUser.lerps();
            }
            return;
        }
        if (getPerformer() instanceof StandEntity stand) {
            setStandFrontOffsetFromAim(stand, Math.min(STAND_NEAREST_BLOCKS, stand.getEffectiveRange()),
                    Math.min(STAND_FARTHEST_BLOCKS, stand.getEffectiveRange()));
            if (move == Move.DRAW_SLASH && stand.isFollowingUser()) {
                drawStart = getSyncedStandOffset();
                setStandOffset(drawStart, Rotations.HEAD, false);
            }
        } else if (move == Move.SLASH) {
            // The arm is in the middle of its swing when the blade comes.
            getPerformer().swing(hand, true);
        }
    }

    @Override
    public void updateStandOffset(StandEntity stand) {
        if (drawStart == null || level().isClientSide()) return;
        // Following places the Stand each tick. Do not carry a falling velocity into the next placement.
        stand.setDeltaMovement(Vec3.ZERO);
        Vec3 previous = getSyncedStandOffset();
        Vec3 offset = previous;
        if (getPhase() == ActionPhase.PERFORM && !stand.isPassenger()) {
            Wielder wielder = wielder();
            if (wielder != null && !BladeStrikes.comesTo(wielder, move.stroke(step), wanted, DASH_CLOSE_ENOUGH_SHARE)) {
                LivingEntity user = wielder.holder();
                double scale = stand.offsetFromUser.horizontalScale(user);
                double distance = drawStart.z * scale + (getPhaseTick() + 1) * dashSpeed();
                Entity mark = standRotationTarget == null ? null : standRotationTarget.getMainEntity();
                Vec3 direction = mark == null ? user.getLookAngle()
                        : mark.getEyePosition().subtract(user.getEyePosition()).normalize();
                Vec3 path = direction.scale(Math.min(distance, stand.getMaxRangeForMovement(user)));
                Vec3 allowed = drawPath(stand, user, path);
                double y = allowed.y / StandUserSize.of(stand).visualScale();
                if (mark == null) {
                    offset = new Vec3(0, y, allowed.horizontalDistance() / scale);
                } else {
                    Vec3 local = allowed.yRot((float) Math.toRadians(user.getYRot()));
                    boolean left = stand.getUserBroadcastedSettings().map(settings -> settings.standSide == HumanoidArm.LEFT).orElse(false);
                    offset = new Vec3((left ? -local.x : local.x) / scale, y, local.z / scale);
                }
            }
        } else if (getPhase() == ActionPhase.RECOVERY) {
            if (drawEnd == null) drawEnd = previous;
            offset = drawEnd.lerp(stand.offsetFromUser.idleOffset, getPhaseRatio());
            LivingEntity user = stand.getUser();
            double scale = stand.offsetFromUser.horizontalScale(user);
            double height = StandUserSize.of(stand).visualScale();
            Vec3 path = StandOffsetFromUser.relativeToAbsolute(offset.multiply(scale, height, scale),
                    Rotations.HEAD, user, stand.getUserBroadcastedSettings());
            Vec3 allowed = drawPath(stand, user, path);
            double share = path.horizontalDistance() == 0 ? 1 : allowed.horizontalDistance() / path.horizontalDistance();
            offset = new Vec3(offset.x * share, allowed.y / height, offset.z * share);
        }
        if (!offset.equals(previous)) {
            setStandOffset(offset, Rotations.HEAD, false);
            stand.offsetFromUser.syncToTracking();
        }
    }

    // Sweep the full body. A raised path must clear the ceiling and gain ground before we settle onto the step.
    private Vec3 drawPath(StandEntity stand, LivingEntity user, Vec3 path) {
        AABB box = stand.getBoundingBox().move(user.position().subtract(stand.position()));
        Vec3 direct = straight(stand, box, path);
        if (direct.horizontalDistanceSqr() < path.horizontalDistanceSqr() && direct.y < STEP_BLOCKS) {
            Vec3 raised = straight(stand, box, new Vec3(path.x, STEP_BLOCKS, path.z));
            if (raised.horizontalDistanceSqr() > direct.horizontalDistanceSqr()) {
                direct = raised;
            }
        }
        double down = Math.max(-STEP_BLOCKS, path.y - direct.y);
        if (down < 0) {
            Vec3 drop = Entity.collideBoundingBox(stand, new Vec3(0, down, 0), box.move(direct), level(), List.of());
            return direct.add(drop);
        }
        return direct;
    }

    private Vec3 straight(StandEntity stand, AABB box, Vec3 path) {
        Vec3 allowed = Entity.collideBoundingBox(stand, path, box, level(), List.of());
        double fraction = 1;
        if (path.x != 0) fraction = Math.min(fraction, allowed.x / path.x);
        if (path.z != 0) fraction = Math.min(fraction, allowed.z / path.z);
        return new Vec3(path.x * fraction, allowed.y, path.z * fraction);
    }

    @Override
    public void onSetPhase(ActionPhase newPhase) {
        LivingEntity body = getPerformer();
        if (glidesOtherwise != null && newPhase != ActionPhase.WINDUP) {
            // From the dash on the server sends every step.
            ((StandEntity) body).offsetFromUser.setLerps(false);
        }
        if (move == Move.FLURRY && newPhase == ActionPhase.RECOVERY) {
            flurryTicks = getPhaseTick();
        }
        // What a Stand strikes does not slow its user.
        userWalkSpeed = newPhase == ActionPhase.RECOVERY || body instanceof StandEntity ? 1 : move.walkShare();
        if (move == Move.DRAW_SLASH && newPhase == ActionPhase.RECOVERY && body.isControlledByLocalInstance()) {
            body.setDeltaMovement(body.getDeltaMovement().multiply(MOTION_LEFT_AFTER_DASH_SHARE, 1, MOTION_LEFT_AFTER_DASH_SHARE));
        }
    }

    @Override
    public void actionTick() {
        if (move == Move.DRAW_SLASH && getPhase() == ActionPhase.PERFORM
                && (level().isClientSide() || !(getPerformer() instanceof StandEntity))) {
            dash();
        }
        Wielder wielder = level().isClientSide() ? null : wielder();
        if (wielder == null || HeldFast.is(wielder.holder())) {
            return;
        }
        if (getPhase() == ActionPhase.PERFORM) {
            strikeWhenDue(wielder);
        }
        if (getPhase() == ActionPhase.RECOVERY) {
            BladeMoves.goOn(wielder, this);
        }
    }

    @Override
    public void onActionCleared(@Nullable EntityActionInstance after) {
        if (glidesOtherwise != null) ((StandEntity) getPerformer()).offsetFromUser.setLerps(glidesOtherwise);
        if (grip != null) {
            BladeMoves.ended(this, grip);
        }
    }

    /** For the strokes of a Stand, as its other blows have it: whoever can catch the blade between their palms asks for it. */
    @Override
    @Nullable
    public InteractionHand getStrikingHand() {
        return move != Move.PHASING && getPerformer() instanceof StandEntity ? hand : null;
    }

    /** A stroke begins where the one before it has left the body. */
    @Override
    public boolean savePrevPoseForAnimTransition(@Nullable EntityActionInstance before) {
        return before instanceof RunningMove;
    }

    /** A guard or a flurry can last: other powers of the same body need not wait for its end. */
    @Override
    public boolean canBeCancelledInto(EntityActionType other) {
        return move == Move.GUARD || move == Move.FLURRY;
    }

    // -- Strokes -----------------------------------------------------------------------------------------------------------

    private void strikeWhenDue(Wielder wielder) {
        int tick = (int) getPhaseTick();
        switch (move) {
            case SLASH, PHASING -> {
                if (tick == 0) {
                    strike(wielder);
                }
            }
            case FLURRY -> {
                if (tick % flurryStrokeTicks == 0) {
                    goOnWithFlurry(wielder);
                }
            }
            case DRAW_SLASH -> endDashWithStroke(wielder);
            case GUARD -> {}
        }
    }

    private StrikeResult strike(Wielder wielder) {
        if (move != Move.SLASH && !(wielder.body() instanceof StandEntity)) {
            wielder.body().swing(wielder.hand(), true);
        }
        Stroke stroke = move.stroke(step);
        return wanted == null ? BladeStrikes.asHolderMeans(wielder, stroke) : BladeStrikes.cut(wielder, stroke, wanted);
    }

    private void goOnWithFlurry(Wielder wielder) {
        if (!Exertion.canPay(wielder.holder(), move.staminaPoints()) || BladeMoves.standBarrages(wielder.holder())) {
            startRecovery();
            return;
        }
        Exertion.pay(wielder.holder(), move.staminaPoints());
        strike(wielder);
    }

    private double dashSpeed() {
        return DASH_BLOCKS_PER_TICK * Move.Timeline.DASH_TICKS / phasesLength.getFloat(ActionPhase.PERFORM);
    }

    private void dash() {
        LivingEntity body = getPerformer();
        if (!body.isControlledByLocalInstance() || body.isPassenger()) {
            return;
        }
        float yaw = body instanceof Mob ? body.getYHeadRot() : body.getYRot();
        Vec3 ahead = Vec3.directionFromRotation(0, yaw).scale(dashSpeed());
        boolean goesOn = !ofAnotherMind || SafeGround.carries(body, ahead);
        if (body instanceof StandEntity stand) {
            if (goesOn) stand.move(MoverType.SELF, ahead);
            return;
        }
        body.setDeltaMovement(goesOn ? ahead.x : 0, body.getDeltaMovement().y, goesOn ? ahead.z : 0);
        body.hasImpulse = true;
    }

    private void endDashWithStroke(Wielder wielder) {
        if (wielder.body() instanceof StandEntity stand && !stand.isFollowingUser()
                && !BladeStrikes.comesTo(wielder, move.stroke(step), wanted, DASH_CLOSE_ENOUGH_SHARE)) {
            dash();
        }
        if (getPhaseTicksLeft() > 1 && !BladeStrikes.comesTo(wielder, move.stroke(step), wanted, DASH_CLOSE_ENOUGH_SHARE)) {
            return;
        }
        boolean missed = strike(wielder).cut().isEmpty();
        if (isOver()) {
            return;
        }
        if (missed) {
            phasesLength.put(ActionPhase.RECOVERY, RECOVERY_AFTER_A_MISS_TICKS);
        } else {
            // It counts for two, and the stroke itself has counted for one.
            Vigor.carryOn(wielder, 1);
        }
        startRecovery();
    }

    // -- Over the wire -----------------------------------------------------------------------------------------------------

    @Override
    public void toBuf(FriendlyByteBuf buf) {
        buf.writeVarInt(step);
        buf.writeEnum(hand);
        buf.writeBoolean(ofAnotherMind);
    }

    @Override
    public void fromBuf(FriendlyByteBuf buf) {
        step = Math.floorMod(buf.readVarInt(), move.steps());
        hand = buf.readEnum(InteractionHand.class);
        ofAnotherMind = buf.readBoolean();
    }
}
