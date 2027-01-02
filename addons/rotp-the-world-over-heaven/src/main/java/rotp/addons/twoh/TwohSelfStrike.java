package rotp.addons.twoh;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteInputs.TouchAbility;
import rotp.addons.twoh.TwohOverwriteInputs.TouchAction;
import rotp.addons.twoh.overwrite.conversion.interop.FormStandPlace;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.selfoverwrite.SelfOverwritePlacement;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser.Rotations;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.AimingEntity;

/**
 * The World Over Heaven stands before its own user, who is in another form, and strikes him: the picture of an overwrite of
 * himself. It winds up for the charge, hurts nobody and writes nothing. It runs under the touch, so a client keeps the
 * touch's action for it. Server.
 */
final class TwohSelfStrike extends TouchAction {
    private TwohSelfStrike(TouchAbility ability) {
        super(ability);
    }

    /**
     * Whatever the Stand is at gives way to the blow.
     *
     * @return null when it cannot strike now, or stands elsewhere, or he is too low for its fist, or only its arms are out in
     *         the arms' mode
     */
    static @Nullable TwohSelfStrike begin(ServerPlayer user, StandEntity stand, SelfOverwriteAct act) {
        if (stand.isArmsOfMode() || stand.isManuallyControlled() || !stand.followingUserIsEnabled() || stand.isBeingRetracted()
                || !SelfOverwritePlacement.reaches(user.getBbHeight())
                || !(StandPower.get(user).getAbility(TwohOverwriteInputs.TOUCH.getId().getPath()) instanceof TouchAbility ability)) {
            return null;
        }
        if (stand.isArmsOnlyMode()) {
            stand.fullSummonFromArms();
            if (StandPower.get(user).getPowerType() instanceof EntityStandType type) type.triggerFullSummonAdvancement(user, stand);
        }
        var strike = new TwohSelfStrike(ability);
        strike.phasesLength.put(ActionPhase.WINDUP, (float) act.chargeTicks());
        strike.phasesLength.put(ActionPhase.PERFORM, 1);
        strike.phasesLength.put(ActionPhase.RECOVERY, (float) SelfOverwriteAct.RELEASE_TICKS - 1);
        ability.initActionFromConfig(strike, stand.level(), user, stand);
        strike.standRotationTarget = new ActionTarget(user);
        strike.aimAs = AimingEntity.STAND;
        strike.setStartingPhase();
        LivingComponentAction.getComponent(stand, PowerClass.STAND).setAction(strike, user, SyncType.TRACKING_AND_SELF);
        if (strike.isOver() || LivingComponentAction.getCurEntityAction(stand, PowerClass.STAND) != strike) return null;
        // the touch before it may have left its target, and the Stand would turn its place toward that
        strike.setTaskTarget(null);
        return strike;
    }

    /** The charge was broken off: the Stand lets go. Nothing when it has gone over to something else. */
    void end() {
        if (isOver()) return;
        forceStop();
        syncPhaseChanges();
    }

    @Override
    public void onActionSet(@Nullable EntityActionInstance previous) {
        if (getPerformer() instanceof StandEntity stand && getPowerUser() instanceof ServerPlayer user) {
            _setStandOffset(stand, before(user, stand), Rotations.HEAD, false, false);
        }
    }

    @Override
    public void actionPerformStart() {
        syncPhaseChanges();
    }

    /** He may have called it for this very write. */
    @Override
    public boolean isHeldBackBySummonLock() {
        return false;
    }

    /** It only looks at him: a target of the move would turn the place where it stands as well. */
    @Override
    protected ActionTarget pressedTaskTarget() {
        return ActionTarget.EMPTY;
    }

    /** The place before him, as an offset: the core stretches an offset with the size, the form and the pose of the user. */
    private static Vec3 before(ServerPlayer user, StandEntity stand) {
        Vec3 blocks = SelfOverwritePlacement.before(Vec3.ZERO, 0, user.getBbWidth(), user.getBbHeight()).feet();
        double added = FormStandPlace.addedBlocks(user, stand, Vec3.directionFromRotation(0, user.getYRot()));
        double ahead = added > 0 ? (blocks.z - added) / stand.offsetFromUser.horizontalScale(user)
                : blocks.z / stretch(user, stand, new Vec3(0, 0, 1));
        return new Vec3(0, blocks.y / stretch(user, stand, new Vec3(0, 1, 0)), ahead);
    }

    /** The blocks that an offset of one block becomes. */
    private static double stretch(ServerPlayer user, StandEntity stand, Vec3 unit) {
        stand.offsetFromUser.setOffset(Vec3.ZERO, Rotations.HEAD, false);
        Vec3 from = stand.offsetFromUser.getPosition(user);
        stand.offsetFromUser.setOffset(unit, Rotations.HEAD, false);
        return stand.offsetFromUser.getPosition(user).distanceTo(from);
    }
}
