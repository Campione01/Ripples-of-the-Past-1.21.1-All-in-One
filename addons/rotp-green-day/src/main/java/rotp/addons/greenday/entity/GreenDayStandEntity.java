package rotp.addons.greenday.entity;

import java.util.UUID;

import rotp.core.api.stand.StandUserSize;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;

import rotp.addons.greenday.GreenDayAddon;
import rotp.addons.greenday.state.GreenDayMoldState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class GreenDayStandEntity extends StandEntity {
    public static final double MOLD_FIELD_RANGE = 128.0D;
    public static final float MOLD_STAMINA_PER_TICK = 1.0F;

    // 1.16 GreenDayStandEntity.getDefaultOffsetFromUser: straight behind
    // the user, 0.5 up, turned with the view yaw, arms-only mode included.
    // The 0.5 is also the default y of task offsets without their own.
    public GreenDayStandEntity(
            EntityType<? extends StandEntity> type,
            Level level) {
        super(type, level);
        Y_OFFSET = 0.5D;
        Vec3 idleOffset = new Vec3(0.0D, Y_OFFSET, -0.75D);
        offsetFromUser = new StandOffsetFromUser(
                this,
                idleOffset,
                StandOffsetFromUser.Rotations.HEAD)
                .armsOnlyIdleOffset(
                        idleOffset,
                        StandOffsetFromUser.Rotations.HEAD)
                .grabOffset(
                        new Vec3(-1.0D, Y_OFFSET, 1.5D));
    }

    @Override
    public double getMaxRange() {
        return getUnscaledMaxRange() * StandUserSize.of(this).rangeScale();
    }

    @Override
    public double getUnscaledMaxRange() {
        return 5.3D;
    }

    public static void tickMoldField(
            ServerLevel level,
            LivingEntity owner,
            StandPower power) {
        GreenDayMoldState state =
                GreenDayMoldState.get(owner);
        if (!state.moldActive()
                || power.getPowerType()
                        != GreenDayAddon.GREEN_DAY.get()) {
            return;
        }

        // 1.16 MCUtil.entitiesAround(..., includeSelf = false, ...): the user
        // is not its own mold source.
        long gameTime = level.getGameTime();
        UUID fieldId = state.moldFieldId();
        // Owner, 2026-12-31: the mold does not fall in stopped time. Whoever is in it already stays in it.
        boolean stillAir = StoppedTime.isStillAround(owner);
        for (LivingEntity target :
                level.getEntitiesOfClass(
                        LivingEntity.class,
                        owner.getBoundingBox().inflate(
                                MOLD_FIELD_RANGE * StandUserSize.stand(owner).rangeScale()),
                        target -> target != owner
                                && target.isAlive()
                                && !(target
                                        instanceof StandEntity)
                                && !GreenDayMoldState
                                        .isImmune(target))) {
            GreenDayMoldState exposure = GreenDayMoldState.get(target);
            if ((stillAir || StoppedTime.isStillAround(target))
                    && !exposure.isExposedTo(owner.getUUID())) {
                continue;
            }
            exposure.markExposed(
                    target,
                    owner.getUUID(),
                    fieldId,
                    gameTime);
        }
        // 1.16 GreenDayStandEntity spread the mold, paid a non-ticking 1 with
        // the result ignored, then switched the mold off once the bar read
        // exactly 0. The payment is booked for the bar's own tick, or a full bar
        // flickers, so what it leaves is reckoned here.
        float left = power.isStaminaInfinite()
                ? power.getStamina()
                : power.getStamina() - power.getStaminaCostShare(MOLD_STAMINA_PER_TICK);
        power.consumeStamina(
                MOLD_STAMINA_PER_TICK, true);
        if (left <= 0.0F) {
            state.setMoldActive(owner, false);
        }
    }
}
