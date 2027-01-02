package rotp.addons.bdth.room;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.room.GhostRoomWorldData.CreatureVisit;
import rotp.core.api.stand.StandNullificationEvent;

public final class GhostCreatureVisits {
    private static final long VISIT_TICKS = 5 * 20;
    private static final int RETURN_CHECK_TICKS = 10;
    private static final int RETURN_TICKET_DISTANCE = 2;
    private static final TicketType<UUID> RETURN_TICKET = TicketType.create("bdth_creature_return", UUID::compareTo, 60);
    private static final UUID CREATURE_ROOM = UUID.nameUUIDFromBytes(
            "burningdownthehouse:creature_shelter".getBytes(StandardCharsets.UTF_8));

    private GhostCreatureVisits() {}

    public static boolean enter(Mob owner, LivingEntity target) {
        return enter(owner, target, () -> true, hidden -> {});
    }

    public static boolean enter(Mob owner, LivingEntity target, BooleanSupplier stillWantsVisit, Consumer<Mob> onEntered) {
        if (!(owner.level() instanceof ServerLevel source) || source.dimension().equals(BdthAddon.GHOST_ROOM)
                || !canVisit(owner, target, source)) {
            return false;
        }
        ServerLevel ghost = source.getServer().getLevel(BdthAddon.GHOST_ROOM);
        GhostRoomWorldData data = GhostRoomWorldData.get(ghost);
        if (data == null) {
            return false;
        }
        GhostRoomWorldData.Room room = data.getOrCreateRoom(CREATURE_ROOM);
        return GhostRoomPreparation.submit(owner, source, ghost, room, owner.getUUID(),
                () -> canVisit(owner, target, source) && target.isAlive() && stillWantsVisit.getAsBoolean(),
                () -> enterPreparedRoom(owner, target, source, ghost, data, room, onEntered), () -> {});
    }

    private static boolean canVisit(Mob owner, LivingEntity target, ServerLevel source) {
        return target != null && target.level() == source && owner.isAlive()
                && !owner.isPassenger() && !owner.isVehicle() && GhostUtil.isBurningDownTheHouseUser(owner);
    }

    private static boolean enterPreparedRoom(Mob owner, LivingEntity target, ServerLevel source, ServerLevel ghost,
            GhostRoomWorldData data, GhostRoomWorldData.Room room, Consumer<Mob> onEntered) {
        Vec3 away = owner.position().subtract(target.position());
        Direction normal = Direction.getNearest(away.x, 0.0, away.z);
        BlockPos wall = owner.blockPosition().relative(normal.getOpposite());
        GhostCrackEntity entrance = GhostCracks.open(owner, wall, normal);
        if (entrance == null) {
            return false;
        }
        GhostRoomBuilder.buildIfNeeded(ghost, room, CREATURE_ROOM);

        Vec3 origin = owner.position();
        boolean noAi = owner.isNoAi();
        boolean invulnerable = owner.isInvulnerable();
        boolean invisible = owner.isInvisible();
        Vec3 entry = GhostRoomBuilder.getEntryPos(room.getOrigin());
        if (!(owner.changeDimension(new DimensionTransition(ghost, entry, Vec3.ZERO, GhostRoomBuilder.getEntryYaw(),
                0.0F, DimensionTransition.PLACE_PORTAL_TICKET)) instanceof Mob hidden)) {
            entrance.discard();
            return false;
        }
        boolean visitEffect = conceal(hidden);
        data.recordCreatureVisit(new CreatureVisit(hidden.getUUID(), entrance.getUUID(), source.dimension(), origin,
                entrance.getYRot(), source.getServer().overworld().getGameTime() + VISIT_TICKS,
                new ChunkPos(hidden.blockPosition()), noAi, invulnerable, invisible, visitEffect));
        entrance.setCreatureVisitor(hidden);
        hidden.setNoAi(true);
        hidden.setInvulnerable(true);
        DimensionTransition.PLACE_PORTAL_TICKET.onTransition(entrance);
        onEntered.accept(hidden);
        return true;
    }

    private static boolean conceal(Mob hidden) {
        MobEffectInstance existing = hidden.getEffect(MobEffects.INVISIBILITY);
        boolean added = false;
        if (existing == null || existing.endsWithin((int) VISIT_TICKS)) {
            int amplifier = existing == null ? 0 : existing.getAmplifier();
            added = hidden.addEffect(new MobEffectInstance(
                    MobEffects.INVISIBILITY, (int) VISIT_TICKS + 20, amplifier, false, false, false));
        }
        hidden.setInvisible(true);
        return added;
    }

    public static void tickEntrance(GhostCrackEntity entrance, ServerLevel source) {
        MinecraftServer server = source.getServer();
        ServerLevel ghost = server.getLevel(BdthAddon.GHOST_ROOM);
        GhostRoomWorldData data = GhostRoomWorldData.get(ghost);
        if (data == null) {
            return;
        }
        CreatureVisit visit = data.creatureVisit(entrance.getOwnerId());
        if (visit == null || !entrance.getUUID().equals(visit.entrance())) {
            entrance.discard();
            return;
        }
        Mob hidden = entrance.getCreatureVisitor();
        if (server.overworld().getGameTime() >= visit.returnAt() && hidden != null
                && hidden.level() == ghost && hidden.isAlive()) {
            returnCreature(server, ghost, data, visit, hidden);
        }
    }

    public static void tickPendingReturns(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (now % RETURN_CHECK_TICKS != 0) {
            return;
        }
        ServerLevel ghost = server.getLevel(BdthAddon.GHOST_ROOM);
        GhostRoomWorldData data = GhostRoomWorldData.get(ghost);
        if (data == null) {
            return;
        }
        for (CreatureVisit visit : data.dueCreatureVisits(now)) {
            if (ghost.getEntity(visit.mob()) instanceof Mob hidden && hidden.isAlive()) {
                returnCreature(server, ghost, data, visit, hidden);
            }
            else if (ghost.areEntitiesLoaded(visit.ghostChunk().toLong())
                    && ghost.getChunkSource().isPositionTicking(visit.ghostChunk().toLong())) {
                clearVisit(server, ghost, data, visit);
            }
            else {
                ghost.resetEmptyTime();
                ghost.getChunkSource().addRegionTicket(RETURN_TICKET, visit.ghostChunk(), RETURN_TICKET_DISTANCE, visit.mob());
            }
        }
    }

    static void closeEntrance(GhostCrackEntity entrance) {
        if (!(entrance.level() instanceof ServerLevel source)) {
            return;
        }
        GhostRoomWorldData data = GhostRoomWorldData.get(source.getServer());
        CreatureVisit visit = data != null ? data.creatureVisit(entrance.getOwnerId()) : null;
        if (visit != null && source.dimension().equals(visit.source()) && entrance.getUUID().equals(visit.entrance())) {
            // The visited creature still has a return even when its external entrance is gone.
            entrance.discard();
        }
    }

    static void returnAffected(StandNullificationEvent.Others event) {
        ServerLevel ghost = event.getLevel();
        if (!ghost.dimension().equals(BdthAddon.GHOST_ROOM)) {
            return;
        }
        GhostRoomWorldData data = GhostRoomWorldData.get(ghost);
        for (CreatureVisit visit : data.activeCreatureVisits()) {
            if (ghost.getEntity(visit.mob()) instanceof Mob hidden && hidden.isAlive()
                    && !event.isCastersOwn(hidden) && GhostNullification.affectsBody(event, hidden)) {
                returnCreature(ghost.getServer(), ghost, data, visit, hidden);
            }
        }
    }

    private static void returnCreature(MinecraftServer server, ServerLevel ghost, GhostRoomWorldData data,
            CreatureVisit visit, Mob hidden) {
        ServerLevel source = server.getLevel(visit.source());
        if (source == null) {
            return;
        }
        GhostRoomPreparation.prepareReturn(hidden, source, visit.position(),
                () -> data.creatureVisit(visit.mob()) == visit,
                () -> finishReturn(server, ghost, data, visit, hidden, source), () -> {});
    }

    private static boolean finishReturn(MinecraftServer server, ServerLevel ghost, GhostRoomWorldData data,
            CreatureVisit visit, Mob hidden, ServerLevel source) {
        Vec3 place = GhostRoomService.returnPlace(source, hidden, visit.position());
        if (hidden.changeDimension(new DimensionTransition(source, place, Vec3.ZERO, visit.yaw(),
                0.0F, DimensionTransition.PLACE_PORTAL_TICKET)) instanceof Mob returned) {
            returned.setNoAi(visit.noAi());
            returned.setInvulnerable(visit.invulnerable());
            if (visit.visitEffect()) {
                returned.removeEffect(MobEffects.INVISIBILITY);
            }
            returned.setInvisible(visit.invisible());
            returned.heal(4.0F);
            clearVisit(server, ghost, data, visit);
            return true;
        }
        return false;
    }

    private static void clearVisit(MinecraftServer server, ServerLevel ghost, GhostRoomWorldData data, CreatureVisit visit) {
        data.removeCreatureVisit(visit.mob());
        ghost.getChunkSource().removeRegionTicket(RETURN_TICKET, visit.ghostChunk(), RETURN_TICKET_DISTANCE, visit.mob());
        ServerLevel source = server.getLevel(visit.source());
        if (source != null && source.getEntity(visit.entrance()) instanceof GhostCrackEntity entrance) {
            entrance.discard();
        }
    }
}
