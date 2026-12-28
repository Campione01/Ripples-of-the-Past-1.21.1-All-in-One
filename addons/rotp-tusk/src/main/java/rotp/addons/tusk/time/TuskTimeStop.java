package rotp.addons.tusk.time;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

public final class TuskTimeStop {
    private static final int STAND_DIVISOR = 6;
    private static final int FLIGHT_DIVISOR = 4;

    private TuskTimeStop() {}

    public static boolean blocked(LivingEntity user) {
        return frozen(user) && TuskAddon.isTuskUser(user) && !powered(user);
    }

    public static boolean powered(LivingEntity user) {
        return goldenSight(user) && !TimeStopRestrictions.isHeldByAbsoluteStop(user);
    }

    // Golden Spin still grants sight when an absolute stop takes away skills and turning.
    public static boolean goldenSight(LivingEntity user) {
        return hasGoldenSpin(user, false);
    }

    private static boolean hasGoldenSpin(LivingEntity user, boolean committedGolden) {
        if (user == null || !user.isAlive() || user.isRemoved() || !TuskConfig.timeStopResistanceEnabled()
                || !TuskAddon.isAct4User(user) || !StandPower.get(user).isSummoned()) {
            return false;
        }
        if (user.level().isClientSide()) {
            TuskState state = TuskAddon.state(user);
            return state != null && state.isInfiniteSpinning() && state.getCavalrySpin() > 0;
        }
        return committedGolden || TuskGoldenSpin.active(user) && TuskGoldenSpin.amount(user) > 0;
    }

    public static boolean frozen(LivingEntity user) {
        if (user == null || user.isRemoved()) {
            return false;
        }
        if (user.level().isClientSide()) {
            return TimeStopState.getClientDisplayInstance(new ChunkPos(user.blockPosition()))
                    .filter(instance -> instance.userId() != user.getId()).isPresent()
                    && TimeStopState.shouldFreezeClientEntity(user);
        }
        if (user.level() instanceof ServerLevel level) {
            var attachment = ModDataAttachmentTypes.TIME_STOP.get();
            if (level.hasData(attachment)) {
                TimeStopState timeStop = level.getData(attachment);
                return foreignStop(user, timeStop) && timeStop.shouldFreeze(user);
            }
        }
        return false;
    }

    private static boolean foreignStop(LivingEntity user, TimeStopState timeStop) {
        ChunkPos chunk = new ChunkPos(user.blockPosition());
        return timeStop.getInstances().stream().anyMatch(instance ->
                instance.isActive() && instance.userId() != user.getId() && instance.covers(chunk));
    }

    // The lock belongs to the outgoing attack. It never fills the rider's gauge.
    private static boolean execution(Entity entity) {
        return switch (entity) {
            case TuskEntity stand -> stand.getAct() == TuskAddon.ACT_4 && stand.executionLocked();
            case NailEntity nail -> nail.isExecutionNail() && nail.getHomingTargetId() >= 0;
            case NailHoleEntity hole -> hole.executionLocked();
            default -> false;
        };
    }

    public static boolean moves(Entity entity) {
        // The client particle engine calls this directly, outside the core's entity tick gate.
        if (TimeStopRestrictions.isHeldByAbsoluteStop(entity)) {
            return false;
        }
        return execution(entity) ? !entity.isRemoved() && TuskConfig.timeStopResistanceEnabled() : slow(entity);
    }

    public static boolean watchingExecution(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getSummonedStandEntity() instanceof TuskEntity stand
                && TuskConfig.timeStopResistanceEnabled() && stand.executionLocked() && frozen(user);
    }

    public static boolean slow(Entity entity) {
        if (entity == null || entity.isRemoved() || execution(entity)
                || entity instanceof TuskEntity tusk && tusk.isExecutionCharging()) {
            return false;
        }
        if (entity.level().isClientSide()) {
            boolean trackedSlow = switch (entity) {
                case TuskEntity stand -> stand.timeStopSlow();
                case NailEntity nail -> nail.timeStopSlow();
                case NailHoleEntity hole -> hole.timeStopSlow();
                default -> false;
            };
            return trackedSlow && TuskConfig.timeStopResistanceEnabled()
                    && !TimeStopRestrictions.isHeldByAbsoluteStop(entity)
                    && TimeStopState.getClientDisplayInstance(new ChunkPos(entity.blockPosition())).isPresent();
        }
        LivingEntity user = switch (entity) {
            case TuskEntity stand when stand.getAct() == TuskAddon.ACT_4 -> stand.getUser();
            case NailEntity nail when nail.getAct() == TuskAddon.ACT_4 && nail.isInfiniteNail() -> nail.getOwner();
            case NailHoleEntity hole when hole.getAct() == TuskAddon.ACT_4 && hole.isInfiniteHole() -> hole.getUser();
            default -> null;
        };
        if (user == null || user.level() != entity.level() || !(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        var attachment = ModDataAttachmentTypes.TIME_STOP.get();
        if (!level.hasData(attachment)) {
            return false;
        }
        TimeStopState timeStop = level.getData(attachment);
        // Spending the gauge preserves the attack's movement, never the user's sight or inputs.
        return timeStop.isTimeStopped(entity) && !TimeStopRestrictions.isHeldByAbsoluteStop(entity)
                && foreignStop(user, timeStop) && hasGoldenSpin(user, switch (entity) {
                    case TuskEntity stand -> stand.hasGoldenAssault();
                    case NailEntity nail -> nail.carrierGolden();
                    case NailHoleEntity hole -> hole.carrierGolden();
                    default -> false;
                });
    }

    public static void trackSlowFlag(Entity entity, Consumer<Boolean> setSlow) {
        if (!entity.level().isClientSide()) {
            // Core attachment ticks still run after a frozen entity loses movement authorization.
            TickingEntityData syncSlow = () -> setSlow.accept(slow(entity));
            syncSlow.addTicking(entity);
        }
    }

    public static boolean step(Entity entity) {
        return !slow(entity) || Math.floorMod(entity.level().getGameTime(), divisor(entity)) == 0;
    }

    public static float partial(Entity entity, float partialTick) {
        if (!slow(entity)) {
            return partialTick;
        }
        int divisor = divisor(entity);
        return (Math.floorMod(entity.level().getGameTime(), divisor) + partialTick) / divisor;
    }

    private static int divisor(Entity entity) {
        return entity instanceof TuskEntity ? STAND_DIVISOR : FLIGHT_DIVISOR;
    }
}
