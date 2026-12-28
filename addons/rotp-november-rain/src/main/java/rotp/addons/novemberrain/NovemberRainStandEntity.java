package rotp.addons.novemberrain;

import javax.annotation.Nullable;

import rotp.addons.novemberrain.ability.NovemberRainStandAbility;
import rotp.addons.novemberrain.ability.NovemberRainStandAbility.NovemberRainAction;
import rotp.addons.novemberrain.ability.RainThreadAbility;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.stand.StandUserSize;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class NovemberRainStandEntity extends StandEntity {
    public NovemberRainStandEntity(
            EntityType<? extends NovemberRainStandEntity> type,
            Level level) {
        super(type, level);
        // 1.0.4 remake NovemberRainEntity: idle and arms-only offsets
        // withYOffset(0, 0, 0), so its model stands over its user.
        Y_OFFSET = 0.0D;
        offsetFromUser = new StandOffsetFromUser(
                this,
                new Vec3(0.0D, Y_OFFSET, 0.0D),
                StandOffsetFromUser.Rotations.HEAD)
                .grabOffset(offsetFromUser.grabIdleOffset);
    }

    @Override
    public boolean canHoldItems() {
        return false;
    }

    public static final double TETHER = 5.0D;
    private static final double VERTICAL_LIMIT = 4.0D;
    private static final double BREAK_DISTANCE = 6.0D;
    private static final double RETURN_STEP = 0.5D;
    /** Blocks a tick at full speed: the walk clip's stride is measured for it (migration/november-rain-move-clips.py). */
    public static final double STRIDE = 0.34D;
    private static final EntityDataAccessor<Boolean> COMMANDED =
            SynchedEntityData.defineId(NovemberRainStandEntity.class, EntityDataSerializers.BOOLEAN);
    private Vec3 anchor;
    /** The area rain the user last chose by hand: spot rain repeats it. */
    private String rainMode = NovemberRainAddon.LIGHT_RAIN_NAME;
    /** The rain a follow order uses (protect or crush), only while it follows its target. */
    @Nullable private String followMode;
    @Nullable private LivingEntity followed;
    @Nullable private EntityActionInstance orderedRain;

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(COMMANDED, false);
    }

    public boolean isCommanded() {
        return entityData.get(COMMANDED);
    }

    @Nullable
    public LivingEntity followedTarget() {
        return followed;
    }

    /** How far from its user the Stand may go, by the user's size. */
    public static double tether(LivingEntity user) {
        return TETHER * rangeScale(user);
    }

    private static double rangeScale(LivingEntity user) {
        return StandUserSize.stand(user).rangeScale();
    }

    public static boolean withinTether(LivingEntity user, Vec3 point) {
        double scale = rangeScale(user);
        return user.distanceToSqr(point) <= Mth.square(TETHER * scale) && Math.abs(point.y - user.getY()) <= VERTICAL_LIMIT * scale;
    }

    /** Whether an order on {@code target} (null: spot rain) may start its rain: one its user could start by hand now. */
    public boolean canOrderRain(@Nullable LivingEntity target, boolean crush) {
        return mayStart(getUserPower(), target == null ? rainMode
                : crush ? NovemberRainAddon.HEAVY_RAIN_NAME : NovemberRainAddon.RAIN_BARRIER_NAME);
    }

    private static boolean mayStart(@Nullable StandPower power, String mode) {
        return power != null && power.getAbility(mode) instanceof NovemberRainStandAbility rain
                && rain.isAbilityUnlocked(power)
                && (PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power) || !power.isAbilityOnCooldown(mode));
    }

    @Override
    public boolean onActionSet(@Nullable EntityActionInstance action) {
        if (followed == null && action != null
                && action.ability instanceof NovemberRainStandAbility rain && rain.rainsOnZone()) {
            rainMode = rain.name();
        }
        return super.onActionSet(action);
    }

    public void sendRain(Vec3 point, @Nullable LivingEntity target, boolean crush) {
        StandEntityManualControlToggle.off(level(), this, true);
        if (getCurStandAction() instanceof NovemberRainAction) {
            getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        anchor = point;
        followed = target;
        orderedRain = null;
        followMode = target == null ? null : crush ? NovemberRainAddon.HEAVY_RAIN_NAME : NovemberRainAddon.RAIN_BARRIER_NAME;
        entityData.set(COMMANDED, true);
    }

    // The core toggle checks the accepted manual flag before giving the player a camera.
    // Its first press during an order only recalls the Stand.
    @Override
    public void setManuallyControlled(boolean value) {
        if (value && isCommanded()) {
            setCanFollowUser(true);
            super.setManuallyControlled(false);
            return;
        }
        super.setManuallyControlled(value);
    }

    private void clearCommand() {
        entityData.set(COMMANDED, false);
        followed = null;
        followMode = null;
        if (orderedRain != null && getCurStandAction() == orderedRain) {
            getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        orderedRain = null;
    }

    private void updateCommand(LivingEntity user) {
        StandPower power = getUserPower();
        if (!user.isAlive() || user.level() != level() || power == null
                || !power.isStaminaInfinite() && power.getStamina() <= 0
                || followed != null && (!followed.isAlive() || followed.level() != level())) {
            StandEntityManualControlToggle.off(level(), this, false);
            return;
        }
        if (followed != null) {
            if (!withinTether(user, followed.position())) {
                if (user instanceof Player player) {
                    player.displayClientMessage(Component.translatable(
                            "rotp_november_rain.message.follow_out_of_range", followed.getDisplayName()), true);
                }
                StandEntityManualControlToggle.off(level(), this, false);
                return;
            }
            anchor = followed.position();
        }
        else if (user.distanceToSqr(anchor) > Mth.square(BREAK_DISTANCE * rangeScale(user))) {
            StandEntityManualControlToggle.off(level(), this, false);
            return;
        }

        Vec3 goal = tetheredPosition(user, anchor);
        Vec3 step = goal.subtract(position());
        setDeltaMovement(Vec3.ZERO);
        if (orderedRain == null && step.lengthSqr() > STRIDE * STRIDE) {
            setPos(tetheredPosition(user, position().add(step.normalize().scale(STRIDE))));
            return;
        }
        // Once overhead, track the target's actual stride. Rain uses its normal synced
        // perform phase and stamina path, without a second charge for motion.
        setPos(goal);
        if (getCurStandAction() == null) {
            String mode = followed != null && followMode != null ? followMode : rainMode;
            if (!mayStart(power, mode)) {
                StandEntityManualControlToggle.off(level(), this, false);
                return;
            }
            NovemberRainStandAbility rain = (NovemberRainStandAbility) power.getAbility(mode);
            orderedRain = rain.initActionOnAbilityUse(level(), user, this, null);
            getStandActionComponent().setAction(orderedRain, user, SyncType.TRACKING_AND_SELF);
        }
    }

    private static Vec3 tetheredPosition(LivingEntity user, Vec3 point) {
        double tether = tether(user);
        double vertical = VERTICAL_LIMIT * rangeScale(user);
        Vec3 offset = point.subtract(user.position());
        if (offset.lengthSqr() > tether * tether) {
            offset = offset.normalize().scale(tether);
        }
        return user.position().add(offset.x, Math.clamp(offset.y, -vertical, vertical), offset.z);
    }

    @Override
    public boolean walksUnderManualControl() {
        LivingEntity user = getUser();
        return user != null && user.onGround() && !user.onClimbable() && !user.isInWater()
                && (onGround() || level().getBlockCollisions(this,
                        getBoundingBox().expandTowards(0, -2.0D, 0)).iterator().hasNext());
    }

    @Override
    public double manualControlHorizontalSpeed(double speed, boolean sneaking) {
        // The core normalizes the input vector, then applies MANUAL_STEP_FACTOR once.
        return super.manualControlHorizontalSpeed(STRIDE / MANUAL_STEP_FACTOR, sneaking);
    }

    @Override
    public double getMaxRangeForMovement(LivingEntity user) {
        return tether(user);
    }

    @Override
    public void setCanFollowUser(boolean enabled) {
        if (enabled && isCommanded()) {
            clearCommand();
        }
        super.setCanFollowUser(enabled);
        anchor = enabled ? null : position();
        if (!enabled) {
            setDeltaMovement(Vec3.ZERO);
        }
    }

    @Override
    public void move(MoverType type, Vec3 motion) {
        super.move(type, motion);
        LivingEntity user = getUser();
        if (user != null && isManuallyControlled()) {
            clampVertical(user);
        }
    }

    private void clampVertical(LivingEntity user) {
        double dy = getY() - user.getY();
        double limit = VERTICAL_LIMIT * rangeScale(user);
        if (Math.abs(dy) > limit) {
            moveWithoutCollision(new Vec3(0, Math.copySign(limit, dy) - dy, 0));
            updateUserOffset(user);
        }
    }

    @Override
    public void retract() {
        Interplay.clearField(this, Element.WATER);
        super.retract();
    }

    @Override
    public void die(DamageSource source) {
        Interplay.clearField(this, Element.WATER);
        super.die(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        Interplay.clearField(this, Element.WATER);
        super.remove(reason);
    }

    @Override
    public void onUnsummonUserInput() {
        if (isManuallyControlled() || !followingUserIsEnabled()) {
            StandEntityManualControlToggle.off(level(), this, false);
        }
        if (getCurStandAction() instanceof NovemberRainAction action) {
            action.onButtonStopHold();
        }
        super.onUnsummonUserInput();
    }

    @Override
    public void tick() {
        boolean walk = isManuallyControlled() && walksUnderManualControl();
        if (isNoGravity() == walk) {
            setNoGravity(!walk);
            if (!walk) {
                setDeltaMovement(Vec3.ZERO);
            }
        }
        super.tick();
    }

    @Override
    public void updatePosition(LivingEntity user) {
        if (user != null && !level().isClientSide() && !followingUserIsEnabled() && !isBeingRetracted()) {
            if (isCommanded()) {
                updateCommand(user);
            }
            else {
                updateAnchor(user);
            }
        }
        super.updatePosition(user);
        if (user != null && isManuallyControlled()) {
            // A stationary controller sends no step when only the user's body moves.
            if (distanceToSqr(user) > Mth.square(tether(user))) {
                move(MoverType.SELF, Vec3.ZERO);
            }
            clampVertical(user);
        }
        if (user != null && isBeingRetracted() && getDeltaMovement().lengthSqr() > 0) {
            setDeltaMovement(getDeltaMovement().normalize().scale(RETURN_STEP));
        }
    }

    private void updateAnchor(LivingEntity user) {
        // Keep the actual anchor even when the tether pulls the body in. Otherwise a
        // walking user could drag the anchor forever without ever reaching six.
        if (anchor == null) {
            anchor = position();
        }
        Vec3 offset = anchor.subtract(user.position());
        if (offset.lengthSqr() > Mth.square(BREAK_DISTANCE * rangeScale(user))) {
            StandEntityManualControlToggle.off(level(), this, false);
        }
        else {
            setDeltaMovement(Vec3.ZERO);
            setPos(tetheredPosition(user, anchor));
        }
    }

    @Override
    public boolean isCloseToUser() {
        if (isBeingRetracted() && getUser() != null) {
            return distanceToSqr(getUser()) <= RETURN_STEP * RETURN_STEP;
        }
        return super.isCloseToUser();
    }

    /** The rain thread digs as a punch of its own strength; nothing else of November Rain breaks blocks by strength. */
    @Override
    public boolean replacesStandBreakStrengthRule(BlockState blockState, Level level, BlockPos blockPos) {
        if (getCurStandAction() instanceof NovemberRainAction action && action.ability instanceof RainThreadAbility) {
            return RainThreadAbility.canDig(blockState, level, blockPos, StandTuning.of(getUserPower()));
        }
        return super.replacesStandBreakStrengthRule(blockState, level, blockPos);
    }

    @Override
    protected boolean guardsHitsOnUser() {
        return getUser() != null && NovemberRainZones.isProtectingUser(this, getUser());
    }
}
