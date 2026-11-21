package rotp.core.subsystems.timestop;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.JojoModConfig;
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
}
