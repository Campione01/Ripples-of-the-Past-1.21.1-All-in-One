package rotp.addons.bdth.room;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.data.GhostCrackLocation;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostCrackEntity;

public final class GhostCracks {
    private GhostCracks() {}

    /**
     * Opens the owner's one external crack. The new endpoint is added first; only once it stands is the previous one
     * closed and the records moved to it, so a refused spawn leaves the old crack and its records as they were.
     */
    @Nullable
    public static GhostCrackEntity open(ServerPlayer user, BlockPos wall, Direction normal) {
        ServerLevel level = user.serverLevel();
        GhostCrackEntity crack = GhostCrackEntity.create(level, user.getUUID(), wall, normal, false);
        if (!level.addFreshEntity(crack) || crack.isRemoved()) {
            return null;
        }
        close(user, crack.getUUID());
        GhostCrackRecords.get(user.server).setActiveCrack(user.getUUID(), crack.getUUID());
        GhostUserData.get(user).setCrack(new GhostCrackLocation(level.dimension(),
                new Vec3(crack.getX(), crack.getY(), crack.getZ()), normal, crack.getUUID()));
        return crack;
    }

    @Nullable
    public static GhostCrackEntity open(LivingEntity user, BlockPos wall, Direction normal) {
        if (user instanceof ServerPlayer player) {
            return open(player, wall, normal);
        }
        if (!(user instanceof Mob) || !(user.level() instanceof ServerLevel level)) {
            return null;
        }
        GhostCrackEntity crack = GhostCrackEntity.create(level, user.getUUID(), wall, normal, false);
        crack.markCreatureEntrance();
        return level.addFreshEntity(crack) && !crack.isRemoved() ? crack : null;
    }

    public static void close(ServerPlayer user) {
        close(user, null);
    }

    private static void close(ServerPlayer user, @Nullable UUID keep) {
        GhostUserData data = GhostUserData.get(user);
        GhostCrackLocation location = data.getCrack();
        if (location != null) {
            ServerLevel level = user.server.getLevel(location.dimension());
            if (level != null) {
                // only what is loaded; an unloaded old endpoint stops being active below and removes itself on load
                AABB area = new AABB(location.pos(), location.pos()).inflate(2.0, 3.0, 2.0);
                level.getEntitiesOfClass(GhostCrackEntity.class, area, crack -> !crack.isRoomExit()
                        && user.getUUID().equals(crack.getOwnerId()) && !crack.getUUID().equals(keep))
                        .forEach(Entity::discard);
                if (location.crackId() != null && !location.crackId().equals(keep)
                        && level.getEntity(location.crackId()) instanceof GhostCrackEntity old) {
                    old.discard();
                }
            }
        }
        if (keep == null) {
            clearActiveCrack(user.server, user.getUUID(), data);
        }
        else if (location != null) {
            data.setCrack(null);
        }
    }

    /** Closes exactly this external endpoint when the server-wide record names it. */
    static boolean closeActive(GhostCrackEntity crack) {
        UUID owner = crack.getOwnerId();
        MinecraftServer server = crack.getServer();
        if (owner == null || server == null || crack.isRoomExit() || !isActiveCrack(crack)) {
            return false;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        crack.discard();
        clearActiveCrack(server, owner, player != null ? GhostUserData.get(player) : null);
        return true;
    }

    private static void clearActiveCrack(MinecraftServer server, UUID owner, @Nullable GhostUserData data) {
        if (data != null && data.getCrack() != null) {
            data.setCrack(null);
        }
        GhostCrackRecords.get(server).setActiveCrack(owner, null);
    }

    /** Whether this crack is its owner's current external crack (a room exit always is). */
    public static boolean isActiveCrack(GhostCrackEntity crack) {
        if (crack.isRoomExit()) {
            return true;
        }
        UUID owner = crack.getOwnerId();
        MinecraftServer server = crack.getServer();
        if (owner == null || server == null) {
            return false;
        }
        return crack.getUUID().equals(GhostCrackRecords.get(server).getActiveCrack(owner));
    }

    public static boolean canHoldCrack(Level level, BlockPos wall, Direction normal) {
        for (int dy = 0; dy < 2; ++dy) {
            BlockPos pos = wall.above(dy);
            // 1.16 hasOpaqueCollisionShape: a full-cube collision shape
            if (level.getBlockState(pos).isCollisionShapeFullBlock(level, pos) && level.isEmptyBlock(pos.relative(normal))) continue;
            return false;
        }
        return true;
    }

    public static BlockPos settleToFloor(Level level, BlockPos wall, Direction normal) {
        BlockPos below;
        for (int i = 0; i < 2 && !level.getBlockState(below = wall.below()).isAir() && level.isEmptyBlock(below.relative(normal)); ++i) {
            wall = below;
        }
        return wall;
    }
}
