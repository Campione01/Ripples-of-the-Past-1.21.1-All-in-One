package rotp.addons.sexpistols.content.revolver.entity;

import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.interplay.StandRedstoneUtil;

/** Compatibility entry points for the Next Album 0.1.13 device interactions now shared with other Stands. */
public final class RevolverRedstone {
    private RevolverRedstone() {}

    public static boolean isPassThroughDevice(BlockState state) {
        return StandRedstoneUtil.isPassThroughDevice(state);
    }

    public static boolean isHitDevice(BlockState state) {
        return StandRedstoneUtil.isHitDevice(state);
    }

    @Nullable
    public static ServerPlayer resolvePlayer(@Nullable Entity owner) {
        return StandRedstoneUtil.resolvePlayer(owner);
    }

    public static void activateAlongPath(ServerLevel level, Vec3 start, Vec3 end, ServerPlayer owner,
            Set<BlockPos> alreadyActivated) {
        StandRedstoneUtil.activateAlongPath(level, start, end, owner, alreadyActivated);
    }

    public static boolean tryActivate(ServerLevel level, BlockPos pos, BlockState state, @Nullable ServerPlayer owner,
            Direction face, @Nullable Vec3 panelReference) {
        return StandRedstoneUtil.tryActivate(level, new BlockHitResult(pos.getCenter(), face, pos, false),
                owner, null, panelReference);
    }
}
