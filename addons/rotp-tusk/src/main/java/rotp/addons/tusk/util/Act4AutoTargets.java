package rotp.addons.tusk.util;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.scores.Team;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class Act4AutoTargets {
    private Act4AutoTargets() {}

    public static boolean friendly(LivingEntity user, Entity target) {
        if (target instanceof HoleBodyEntity body && body.owner() != null) {
            return friendly(user, body.owner());
        }
        if (allied(user, target) || target.isPassengerOfSameVehicle(user)
                || target instanceof OwnableEntity pet && alliedOwner(user, pet.getOwnerUUID())) {
            return true;
        }

        for (Entity rider : target.getPassengers()) {
            if (allied(user, rider) || rider instanceof OwnableEntity pet && alliedOwner(user, pet.getOwnerUUID()) || friendly(user, rider)) {
                return true;
            }
        }
        return false;
    }

    private static boolean allied(LivingEntity user, Entity target) {
        return target == user || user.isAlliedTo(target) || user.getTeam() != null && user.getTeam() == target.getTeam();
    }

    private static boolean alliedOwner(LivingEntity user, UUID owner) {
        if (owner == null) {
            return false;
        }
        if (owner.equals(user.getUUID())) {
            return true;
        }
        if (user.level() instanceof ServerLevel world) {
            Entity entity = findOwner(world, owner);
            return entity != null ? allied(user, entity) : isOfflineTeammate(user, world, owner);
        }
        return false;
    }

    public static boolean protectedTeam(LivingEntity user, Entity target) {
        if (belongsToUser(user, target, new HashSet<>())) {
            return true;
        }
        Team team = user.getTeam();
        return team != null && !team.isAllowFriendlyFire() && belongsToTeam(user, target, new HashSet<>());
    }

    private static boolean belongsToUser(LivingEntity user, Entity target, Set<UUID> seen) {
        if (target == null || !seen.add(target.getUUID())) {
            return false;
        }
        if (target == user) {
            return true;
        }
        if (target instanceof OwnableEntity owned && owned.getOwnerUUID() != null) {
            UUID owner = owned.getOwnerUUID();
            if (user.getUUID().equals(owner)
                    || user.level() instanceof ServerLevel world && belongsToUser(user, world.getEntity(owner), seen)) {
                return true;
            }
        }
        if (target instanceof StandEntity stand && belongsToUser(user, stand.getUser(), seen)
                || target instanceof HoleBodyEntity body && belongsToUser(user, body.owner(), seen)
                || target instanceof TraceableEntity summon && belongsToUser(user, summon.getOwner(), seen)) {
            return true;
        }
        for (Entity rider : target.getPassengers()) {
            if (belongsToUser(user, rider, seen)) {
                return true;
            }
        }
        return false;
    }

    private static boolean belongsToTeam(LivingEntity user, Entity target, Set<UUID> seen) {
        if (target == null || !seen.add(target.getUUID())) {
            return false;
        }
        if (target == user || target.getTeam() == user.getTeam()) {
            return true;
        }
        if (target instanceof OwnableEntity owned && teamOwner(user, owned.getOwnerUUID(), seen)
                || target instanceof StandEntity stand && belongsToTeam(user, stand.getUser(), seen)
                || target instanceof HoleBodyEntity body && belongsToTeam(user, body.owner(), seen)
                || target instanceof TraceableEntity summon && belongsToTeam(user, summon.getOwner(), seen)) {
            return true;
        }
        for (Entity rider : target.getPassengers()) {
            if (belongsToTeam(user, rider, seen)) {
                return true;
            }
        }
        return false;
    }

    private static boolean teamOwner(LivingEntity user, UUID owner, Set<UUID> seen) {
        if (owner == null) {
            return false;
        }
        if (owner.equals(user.getUUID())) {
            return true;
        }
        if (user.level() instanceof ServerLevel world) {
            Entity entity = findOwner(world, owner);
            return entity != null ? belongsToTeam(user, entity, seen) : isOfflineTeammate(user, world, owner);
        }
        return false;
    }

    private static Entity findOwner(ServerLevel world, UUID owner) {
        Entity player = world.getServer().getPlayerList().getPlayer(owner);
        return player != null ? player : world.getEntity(owner);
    }

    private static boolean isOfflineTeammate(LivingEntity user, ServerLevel world, UUID owner) {
        GameProfileCache cache = world.getServer().getProfileCache();
        return user.getTeam() != null && cache != null
                && cache.get(owner).map(profile -> world.getScoreboard().getPlayersTeam(profile.getName()) == user.getTeam()).orElse(false);
    }
}
