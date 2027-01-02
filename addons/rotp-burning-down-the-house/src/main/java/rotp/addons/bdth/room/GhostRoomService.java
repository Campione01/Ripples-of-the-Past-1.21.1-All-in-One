package rotp.addons.bdth.room;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.data.GhostCrackLocation;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.core.api.world.StandingPlaces;

/**
 * Entering and leaving the ghost room. Permission is asked when the squeeze starts and again when it ends, against the
 * exact crack entity, its dimension and reach and the owner's current invitations; a return record is written only
 * after the move into the room succeeded, and is kept apart from permission, so revocation ejects without forgetting
 * where to send the guest.
 */
public final class GhostRoomService {
    public static final int EXPEL_CHECK_PERIOD = 10;
    public static final double CRACK_REACH = 3.0;
    /** Reach at the end of the squeeze: the donor's 3-block search, plus room to sway while squashed. */
    public static final double COMMIT_REACH = CRACK_REACH + 1.0;
    private static final Set<UUID> PENDING_RESTOCK = new HashSet<>();

    private GhostRoomService() {}

    /** 1.16 canEnter: an online owner must hold the Stand and have invited the guest; an offline owner's saved guests may. */
    public static boolean canEnter(MinecraftServer server, UUID roomOwner, ServerPlayer who) {
        GhostRoomWorldData data = GhostRoomWorldData.get(server);
        GhostRoomWorldData.Room room = data != null ? data.getRoom(roomOwner) : null;
        ServerPlayer owner = server.getPlayerList().getPlayer(roomOwner);
        if (owner == null) {
            return room != null && room.isGuest(who.getUUID());
        }
        if (!GhostUtil.isBurningDownTheHouseUser(owner)) {
            return false;
        }
        GhostUserData ownerData = GhostUserData.get(owner);
        if (room != null) {
            room.setGuests(ownerData.getInvited());
        }
        return who.getUUID().equals(roomOwner) || ownerData.isInvited(who.getUUID());
    }

    /** Whether {@code who} may stay in the owner's room now; a stored return position grants nothing. */
    public static boolean mayStay(MinecraftServer server, UUID roomOwner, ServerPlayer who) {
        return who.getUUID().equals(roomOwner) || canEnter(server, roomOwner, who);
    }

    public static void syncInvitations(ServerPlayer owner) {
        GhostRoomWorldData data = GhostRoomWorldData.get(owner.server);
        GhostRoomWorldData.Room room = data != null ? data.getRoom(owner.getUUID()) : null;
        if (room != null) {
            room.setGuests(GhostUserData.get(owner).getInvited());
        }
    }

    @Nullable
    public static GhostCrackEntity findCrackNear(Player player, UUID owner, double radius) {
        return nearest(player, radius, crack -> owner.equals(crack.getOwnerId()));
    }

    @Nullable
    public static GhostCrackEntity findAnyCrackNear(Player player, double radius) {
        return nearest(player, radius, crack -> crack.getOwnerId() != null);
    }

    @Nullable
    public static GhostCrackEntity findEnterableCrack(ServerPlayer player, double radius) {
        return nearest(player, radius, crack -> crack.getOwnerId() != null && GhostCracks.isActiveCrack(crack)
                && canEnter(player.server, crack.getOwnerId(), player));
    }

    @Nullable
    private static GhostCrackEntity nearest(Player player, double radius, java.util.function.Predicate<GhostCrackEntity> filter) {
        AABB area = player.getBoundingBox().inflate(radius);
        GhostCrackEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (GhostCrackEntity crack : player.level().getEntitiesOfClass(GhostCrackEntity.class, area,
                crack -> !crack.isRoomExit() && filter.test(crack))) {
            double dist = crack.distanceToSqr(player);
            if (dist < best) {
                best = dist;
                nearest = crack;
            }
        }
        return nearest;
    }

    public static void useCrack(GhostCrackEntity crack, Player player) {
        if (!(player instanceof ServerPlayer user)) {
            return;
        }
        if (crack.isRoomExit()) {
            if (GhostUtil.isInGhostRoom(user)) {
                leave(user, crack.getNormal());
            }
            return;
        }
        UUID owner = crack.getOwnerId();
        if (owner == null || !GhostCracks.isActiveCrack(crack) || !canEnter(user.server, owner, user)) {
            crackUnknown(user);
            return;
        }
        enter(user, owner, crack);
    }

    public static boolean enter(ServerPlayer player, UUID roomOwner, GhostCrackEntity crack) {
        ServerLevel ghostLevel = player.server.getLevel(BdthAddon.GHOST_ROOM);
        if (GhostRoomWorldData.get(ghostLevel) == null) {
            player.displayClientMessage(Component.translatable("message.burningdownthehouse.no_dimension"), true);
            return false;
        }
        UUID crackId = crack.getUUID();
        ServerLevel source = player.serverLevel();
        return GhostTransitions.start(player, roomOwner, crack.getNormal().getOpposite(),
                () -> commitEnter(player, roomOwner, crackId, source));
    }

    private static void commitEnter(ServerPlayer player, UUID roomOwner, UUID crackId, ServerLevel source) {
        ServerLevel ghostLevel = player.server.getLevel(BdthAddon.GHOST_ROOM);
        GhostRoomWorldData data = GhostRoomWorldData.get(ghostLevel);
        GhostCrackEntity crack = player.level() == source && source.getEntity(crackId) instanceof GhostCrackEntity c
                && c.isAlive() ? c : null;
        if (data == null || crack == null || !canEnterCrack(player, roomOwner, crack)) {
            crackUnknown(player);
            GhostTransitions.sendSquash(player, Direction.SOUTH, GhostTransitions.EXPAND_TICKS, false);
            return;
        }
        GhostRoomWorldData.Room room = data.getOrCreateRoom(roomOwner);
        GhostRoomPreparation.submit(player, source, ghostLevel, room, roomOwner,
                () -> canEnterCrack(player, roomOwner, crack),
                () -> enterPreparedRoom(player, ghostLevel, roomOwner, room, crack, source),
                () -> {
                    if (GhostTransitions.isLive(player)) {
                        GhostTransitions.sendSquash(player, Direction.SOUTH, GhostTransitions.EXPAND_TICKS, false);
                    }
                });
    }

    private static boolean canEnterCrack(ServerPlayer player, UUID roomOwner, GhostCrackEntity crack) {
        return crack.isAlive() && player.level() == crack.level() && roomOwner.equals(crack.getOwnerId())
                && GhostCracks.isActiveCrack(crack)
                && player.getBoundingBox().inflate(COMMIT_REACH).intersects(crack.getBoundingBox())
                && canEnter(player.server, roomOwner, player);
    }

    private static boolean enterPreparedRoom(ServerPlayer player, ServerLevel ghostLevel, UUID roomOwner,
            GhostRoomWorldData.Room room, GhostCrackEntity crack, ServerLevel source) {
        if (!room.isBuilt()) {
            GhostRoomBuilder.buildIfNeeded(ghostLevel, room, roomOwner);
        }
        else if (ghostLevel.getGameTime() - room.getLastRestock() >= GhostRoomBuilder.RESTOCK_PERIOD) {
            PENDING_RESTOCK.add(roomOwner);
        }
        GhostCrackLocation entry = new GhostCrackLocation(source.dimension(),
                new Vec3(crack.getX(), crack.getY(), crack.getZ()), crack.getNormal(), crack.getUUID());
        Vec3 pos = GhostRoomBuilder.getEntryPos(room.getOrigin());
        player.teleportTo(ghostLevel, pos.x, pos.y, pos.z, GhostRoomBuilder.getEntryYaw(), 0.0F);
        if (player.level() != ghostLevel) {
            GhostTransitions.sendSquash(player, Direction.SOUTH, GhostTransitions.EXPAND_TICKS, false);
            return false;
        }
        room.setEntry(player.getUUID(), entry);
        if (player.getUUID().equals(roomOwner)) {
            room.setExit(entry);
        }
        settle(player);
        GhostTransitions.sendSquash(player, Direction.SOUTH, GhostTransitions.EXPAND_TICKS, false);
        return true;
    }

    public static boolean leave(ServerPlayer player, Direction exitCrackNormal) {
        if (!GhostUtil.isInGhostRoom(player)) {
            return false;
        }
        return GhostTransitions.start(player, exitCrackNormal.getOpposite(), () -> {
            if (GhostUtil.isInGhostRoom(player)) {
                teleportOut(player, true);
            }
        });
    }

    @Nullable
    private static GhostRoomWorldData.Room findRoomFor(@Nullable GhostRoomWorldData data, ServerPlayer player) {
        if (data == null) {
            return null;
        }
        UUID at = data.getRoomAt(player.blockPosition());
        if (at != null) {
            return data.getRoom(at);
        }
        GhostRoomWorldData.Room own = data.getRoom(player.getUUID());
        return own != null ? own : data.getRoomWithEntry(player.getUUID());
    }

    public static void teleportOut(ServerPlayer player, boolean withExpandEffect) {
        MinecraftServer server = player.server;
        GhostRoomWorldData data = GhostRoomWorldData.get(server);
        GhostRoomWorldData.Room room = findRoomFor(data, player);
        GhostCrackLocation exit = room != null ? room.getEntry(player.getUUID()) : null;
        if (exit == null && room != null) {
            exit = room.getExit();
        }
        ServerLevel destination = exit != null ? server.getLevel(exit.dimension()) : null;
        if (destination != null) {
            GhostCrackLocation target = exit;
            GhostRoomPreparation.prepareReturn(player, destination, target.exitPos(),
                    () -> GhostUtil.isInGhostRoom(player),
                    () -> {
                        Vec3 pos = returnPlace(destination, player, target.exitPos());
                        player.teleportTo(destination, pos.x, pos.y, pos.z, target.exitYaw(), 0.0F);
                        finishExit(player, target.normal(), withExpandEffect);
                        return player.level() == destination;
                    }, () -> {
                        if (withExpandEffect && GhostTransitions.isLive(player) && GhostUtil.isInGhostRoom(player)) {
                            GhostTransitions.sendSquash(player, target.normal(), GhostTransitions.EXPAND_TICKS, false);
                        }
                    });
            return;
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0.0F, 0.0F);
        finishExit(player, Direction.SOUTH, withExpandEffect);
    }

    private static void finishExit(ServerPlayer player, Direction facing, boolean withExpandEffect) {
        settle(player);
        if (withExpandEffect && !GhostUtil.isInGhostRoom(player)) {
            GhostTransitions.sendSquash(player, facing, GhostTransitions.EXPAND_TICKS, false);
        }
    }

    static Vec3 returnPlace(ServerLevel destination, LivingEntity body, Vec3 saved) {
        Vec3 place = StandingPlaces.find(destination, body, body.getDimensions(body.getPose()), saved, saved.y, 1, 1, 1);
        return place != null ? place : saved;
    }

    private static void returnToOwnRoom(ServerPlayer player, GhostRoomWorldData.Room room) {
        ServerLevel level = player.server.getLevel(BdthAddon.GHOST_ROOM);
        if (level == null) {
            return;
        }
        GhostRoomPreparation.submit(player, level, level, room, null,
                () -> player.getY() < room.getOrigin().getY() - 8,
                () -> {
                    GhostRoomBuilder.buildIfNeeded(level, room, player.getUUID());
                    Vec3 pos = GhostRoomBuilder.getEntryPos(room.getOrigin());
                    player.teleportTo(level, pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
                    settle(player);
                    return true;
                }, () -> {});
    }

    private static void settle(ServerPlayer player) {
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    private static void crackUnknown(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("message.burningdownthehouse.crack_unknown"), true);
    }

    /** The ghost level's tick: due restocks once the room's entities are loaded, and every 10 ticks who may stay. */
    public static void tickGhostLevel(ServerLevel level) {
        GhostRoomWorldData data = GhostRoomWorldData.get(level);
        if (data == null) {
            return;
        }
        if (!PENDING_RESTOCK.isEmpty()) {
            PENDING_RESTOCK.removeIf(owner -> {
                GhostRoomWorldData.Room room = data.getRoom(owner);
                if (room == null || level.getGameTime() - room.getLastRestock() < GhostRoomBuilder.RESTOCK_PERIOD) {
                    return true;
                }
                if (!GhostRoomPreparation.floorReady(level, room.getOrigin())) {
                    return false;
                }
                GhostRoomBuilder.restock(level, room.getOrigin());
                room.setLastRestock(level.getGameTime());
                return true;
            });
        }
        if (level.getGameTime() % EXPEL_CHECK_PERIOD != 0L) {
            return;
        }
        for (ServerPlayer player : level.players().toArray(new ServerPlayer[0])) {
            if (GhostTransitions.isInTransition(player)) continue;
            UUID roomOwner = data.getRoomAt(player.blockPosition());
            if (roomOwner == null) {
                GhostRoomWorldData.Room ownRoom = data.getRoom(player.getUUID());
                if (ownRoom == null) {
                    teleportOut(player, true);
                }
                else if (player.getY() < ownRoom.getOrigin().getY() - 8) {
                    returnToOwnRoom(player, ownRoom);
                }
                continue;
            }
            if (!mayStay(level.getServer(), roomOwner, player)) {
                teleportOut(player, true);
            }
        }
    }

    public static void clear() {
        PENDING_RESTOCK.clear();
    }
}
