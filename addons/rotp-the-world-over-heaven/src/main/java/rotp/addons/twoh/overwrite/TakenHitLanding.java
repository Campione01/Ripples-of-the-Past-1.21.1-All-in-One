package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;

/** The way back to where a blow found its victim, under the rules of the other position writes. */
public final class TakenHitLanding {
    private static final double EPSILON = 1.0E-7;

    private TakenHitLanding() {}

    public static boolean bringBack(ServerPlayer player, ServerLevel level, Vec3 place) {
        boolean across = level != player.serverLevel();
        if (player.isVehicle() || TwohConfig.overwriteBlocked(level) || across && !mayCross(player, level)) return false;
        Vec3 spot = spot(player, level, place);
        if (spot == null || !mayStand(player, level, BlockPos.containing(spot))
                || !PositionRestrictions.canTeleport(player, level.dimension(), spot)) {
            return false;
        }
        player.stopRiding();
        boolean moved = across
                ? player.changeDimension(new DimensionTransition(level, spot, Vec3.ZERO, player.getYRot(), player.getXRot(),
                        DimensionTransition.PLACE_PORTAL_TICKET)) == player && player.level() == level
                : player.teleportTo(level, spot.x, spot.y, spot.z, Set.of(), player.getYRot(), player.getXRot())
                        && player.position().distanceToSqr(spot) < EPSILON;
        if (moved) OverwritePosition.setMomentum(player, Vec3.ZERO);
        return moved;
    }

    private static boolean mayCross(ServerPlayer player, ServerLevel level) {
        return level.dimension() != TwohRealm.DIMENSION && player.level().dimension() != TwohRealm.DIMENSION
                && !StandProof.carriesProtected(player) && player.canChangeDimensions(player.level(), level);
    }

    @Nullable
    private static Vec3 spot(ServerPlayer player, ServerLevel level, Vec3 place) {
        var bounds = PositionLanding.bounds(player);
        return PositionLanding.safety(level, place, bounds, player, null, List.of()) == PositionLanding.Safety.SUPPORTED
                ? place : PositionLanding.find(level, place, bounds, player, null, List.of());
    }

    private static boolean mayStand(ServerPlayer player, ServerLevel level, BlockPos feet) {
        return level.mayInteract(player, feet) && (!TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION)
                || !EventHooks.onBlockPlace(player, BlockSnapshot.create(level.dimension(), level, feet), Direction.UP));
    }
}
