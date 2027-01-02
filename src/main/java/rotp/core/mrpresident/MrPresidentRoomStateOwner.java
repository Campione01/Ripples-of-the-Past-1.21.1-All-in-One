package rotp.core.mrpresident;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.world.FinishedChunks;
import rotp.core.api.world.StandingPlaces;
import rotp.core.core.JojoMod;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.world.dimension.ModDimensions;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class MrPresidentRoomStateOwner extends SavedData {
	private static final String FILE_NAME = JojoMod.MOD_ID + "-mr_president_room_state";
	private static final SavedData.Factory<MrPresidentRoomStateOwner> FACTORY =
			new SavedData.Factory<>(MrPresidentRoomStateOwner::new, MrPresidentRoomStateOwner::load);
	public static final ResourceLocation ROOM_TEMPLATE = JojoMod.resLoc("mr_president_room");
	private static final double ROOM_INSIDE_Y = 200.0D;
	private static final int ROOM_ENTER_X_OFFSET = 8;
	private static final int ROOM_ENTER_Y_OFFSET = 6;
	private static final int ROOM_ENTER_Z_OFFSET = 8;
	private static final List<BlockPos> WALL_OFFSETS = makeWallOffsets(false);
	private static final List<BlockPos> CEILING_OFFSETS = makeWallOffsets(true);
	private static final int ROOM_EDGE = 16;
	private static final int ROOM_VOLUME = ROOM_EDGE * ROOM_EDGE * ROOM_EDGE;
	static final int ROOM_WORK_WAIT_TICKS = 100;
	private static final int BLOCKS_PER_TICK = 512;
	private static final int RETURNS_PER_TICK = 64;
	private static final int ENTITY_TICKET_RADIUS = 2;
	// a kidnapping's own time, and what the place of return may take to load
	static final int KIDNAP_HOLD_TICKS = MrPresidentPlayerRooms.KIDNAP_TICKS + 200;
	static final TicketType<UUID> ROOM_WORK_TICKET =
			TicketType.create("jojo_ripples_room_work", Comparator.<UUID>naturalOrder());

	private final ResourceKey<Level> entryDimension;
	private final Map<UUID, RoomRecord> roomsByTurtle = new HashMap<>();
	private final Set<UUID> lockedRooms = new HashSet<>();
	private final Map<UUID, RoomWorkKind> queuedRoomWork = new LinkedHashMap<>();
	private final Map<UUID, Long> roomWorkRetryAfter = new HashMap<>();
	private final Set<UUID> retiringCopyRooms = new HashSet<>();
	private ActiveRoomWork activeRoomWork;
	private final Map<UUID, PendingExit> pendingExits = new HashMap<>();
	// a player owner's room (the player's UUID in the turtle's place): who he kidnapped, the ticks until each goes back,
	// and the key marker he left where he went in (the rotp_mrpresident add-on)
	private final Map<UUID, Kidnappings> kidnappedByOwner = new HashMap<>();
	private final Map<UUID, UUID> markerByOwner = new HashMap<>();

	public MrPresidentRoomStateOwner() {
		this(ModDimensions.MR_PRESIDENT);
	}

	private MrPresidentRoomStateOwner(ResourceKey<Level> entryDimension) {
		this.entryDimension = entryDimension;
	}

	private static List<BlockPos> makeWallOffsets(boolean ceiling) {
		List<BlockPos> offsets = new ArrayList<>();
		if (ceiling) {
			for (int x = 4; x <= 11; x++) {
				for (int z = 4; z <= 11; z++) {
					offsets.add(new BlockPos(x, 10, z));
				}
			}
			return offsets;
		}
		for (int x = 4; x <= 11; x++) {
			for (int y = 6; y <= 9; y++) {
				offsets.add(new BlockPos(x, y, 3));
				offsets.add(new BlockPos(x, y, 12));
			}
		}
		for (int z = 4; z <= 11; z++) {
			for (int y = 6; y <= 9; y++) {
				offsets.add(new BlockPos(3, y, z));
				offsets.add(new BlockPos(12, y, z));
			}
		}
		for (int x = 4; x <= 11; x++) {
			for (int z = 4; z <= 11; z++) {
				offsets.add(new BlockPos(x, 5, z));
			}
		}
		return offsets;
	}

	public static MrPresidentRoomStateOwner load(CompoundTag nbt, HolderLookup.Provider registries) {
		return loadRooms(nbt, ModDimensions.MR_PRESIDENT);
	}

	private static MrPresidentRoomStateOwner loadRooms(CompoundTag nbt, ResourceKey<Level> entryDimension) {
		MrPresidentRoomStateOwner data = new MrPresidentRoomStateOwner(entryDimension);
		ListTag rooms = nbt.getList("Rooms", Tag.TAG_COMPOUND);
		for (Tag element : rooms) {
			if (element instanceof CompoundTag roomNbt) {
				RoomRecord room = RoomRecord.fromNbt(roomNbt);
				if (room != null && !holdsNothing(room)) {
					data.roomsByTurtle.put(room.turtleUuid(), room);
				}
				else if (room != null) {
					data.setDirty();
				}
			}
		}
		for (Tag element : nbt.getList("Kidnapped", Tag.TAG_COMPOUND)) {
			if (element instanceof CompoundTag entry && entry.hasUUID("Owner") && entry.hasUUID("Id")) {
				Kidnappings kidnapped = data.kidnappedByOwner.computeIfAbsent(entry.getUUID("Owner"), owner -> new Kidnappings());
				kidnapped.ticksLeft.put(entry.getUUID("Id"), entry.getInt("Ticks"));
				if (entry.getBoolean("Player")) kidnapped.players.add(entry.getUUID("Id"));
				if (entry.getBoolean("OwnerIsCreature")) kidnapped.ownedByCreature = true;
			}
		}
		for (Tag element : nbt.getList("Markers", Tag.TAG_COMPOUND)) {
			if (element instanceof CompoundTag entry && entry.hasUUID("Owner") && entry.hasUUID("Marker")) {
				data.markerByOwner.put(entry.getUUID("Owner"), entry.getUUID("Marker"));
			}
		}
		for (Tag element : nbt.getList("RetiringCopyRooms", Tag.TAG_COMPOUND)) {
			if (element instanceof CompoundTag entry && entry.hasUUID("Owner")) data.retiringCopyRooms.add(entry.getUUID("Owner"));
		}
		for (Tag element : nbt.getList("PendingCopyRoomCleanup", Tag.TAG_COMPOUND)) {
			if (element instanceof CompoundTag entry && entry.hasUUID("Owner")) {
				data.queuedRoomWork.put(entry.getUUID("Owner"), RoomWorkKind.RETIRE_COPY);
			}
		}
		for (Tag element : nbt.getList("PendingRoomWork", Tag.TAG_COMPOUND)) {
			if (element instanceof CompoundTag entry && entry.hasUUID("Owner")) {
				RoomWorkKind kind = RoomWorkKind.fromSavedName(entry.getString("Kind"));
				if (kind != null) data.queuedRoomWork.putIfAbsent(entry.getUUID("Owner"), kind);
			}
		}
		return data;
	}

	/**
	 * A record of a room that was never placed, with nobody in it: what a copy of a turtle outside the world (King
	 * Crimson's Epitaph) left under its own UUID before it was kept out. Its owner, if it is a real one, makes it again
	 * on its next tick or use, and nothing of the room is lost.
	 */
	static boolean holdsNothing(RoomRecord room) {
		return !room.generated() && roomSection(room) == null && room.occupyingPlayer() == null
				&& room.enteredEntities().isEmpty();
	}

	public static MrPresidentRoomStateOwner get(MinecraftServer server) {
		ServerLevel mrPresidentLevel = server.getLevel(ModDimensions.MR_PRESIDENT);
		DimensionDataStorage storage = mrPresidentLevel != null
				? mrPresidentLevel.getDataStorage()
				: server.overworld().getDataStorage();
		MrPresidentRoomStateOwner data = storage.computeIfAbsent(FACTORY, FILE_NAME);
		if (mrPresidentLevel != null) {
			DimensionDataStorage legacyStorage = server.overworld().getDataStorage();
			MrPresidentRoomStateOwner legacyData = legacyStorage.get(FACTORY, FILE_NAME);
			if (legacyData != null && legacyData != data && data.roomsByTurtle.isEmpty() && !legacyData.roomsByTurtle.isEmpty()) {
				data.copyRoomsFrom(legacyData);
			}
		}
		return data;
	}

	private void copyRoomsFrom(MrPresidentRoomStateOwner other) {
		roomsByTurtle.clear();
		roomsByTurtle.putAll(other.roomsByTurtle);
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag nbt = new CompoundTag();
		ListTag rooms = new ListTag();
		for (RoomRecord room : roomsByTurtle.values()) {
			rooms.add(room.toNbt());
		}
		nbt.put("Rooms", rooms);
		ListTag kidnapped = new ListTag();
		kidnappedByOwner.forEach((owner, held) -> held.ticksLeft.forEach((id, ticks) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Owner", owner);
			entry.putUUID("Id", id);
			entry.putInt("Ticks", ticks);
			if (held.players.contains(id)) entry.putBoolean("Player", true);
			if (held.ownedByCreature) entry.putBoolean("OwnerIsCreature", true);
			kidnapped.add(entry);
		}));
		if (!kidnapped.isEmpty()) {
			nbt.put("Kidnapped", kidnapped);
		}
		ListTag markers = new ListTag();
		markerByOwner.forEach((owner, marker) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Owner", owner);
			entry.putUUID("Marker", marker);
			markers.add(entry);
		});
		if (!markers.isEmpty()) {
			nbt.put("Markers", markers);
		}
		ListTag retiring = new ListTag();
		retiringCopyRooms.forEach(owner -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Owner", owner);
			retiring.add(entry);
		});
		if (!retiring.isEmpty()) nbt.put("RetiringCopyRooms", retiring);
		ListTag pendingCopies = new ListTag();
		ListTag pending = new ListTag();
		queuedRoomWork.forEach((owner, kind) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Owner", owner);
			if (kind == RoomWorkKind.RETIRE_COPY) {
				pendingCopies.add(entry);
			}
			else {
				entry.putString("Kind", kind.name());
				pending.add(entry);
			}
		});
		if (!pendingCopies.isEmpty()) nbt.put("PendingCopyRoomCleanup", pendingCopies);
		if (!pending.isEmpty()) nbt.put("PendingRoomWork", pending);
		return nbt;
	}

	public RoomRecord getOrCreateForTurtle(UUID turtleUuid) {
		RoomRecord room = roomsByTurtle.get(turtleUuid);
		if (room == null) {
			room = new RoomRecord(turtleUuid, UUID.randomUUID(), false, null, null, null, null, null, List.of(), null, null, null, null,
					null, null, null, null);
			roomsByTurtle.put(turtleUuid, room);
			setDirty();
		}
		return room;
	}

	public boolean rememberTurtlePosition(CocoJumboTurtleEntity turtle) {
		RoomRecord record = getOrCreateForTurtle(turtle.getUUID());
		RoomRecord updated = new RoomRecord(
				record.turtleUuid(),
				record.roomId(),
				record.generated(),
				record.roomLevel(),
				record.roomSectionX(),
				record.roomSectionY(),
				record.roomSectionZ(),
				record.occupyingPlayer(),
				record.enteredEntities(),
				record.returnLevel(),
				record.returnX(),
				record.returnY(),
				record.returnZ(),
				turtle.level().dimension().location().toString(),
				turtle.getX(),
				turtle.getY(1.0D),
				turtle.getZ());
		roomsByTurtle.put(record.turtleUuid(), updated);
		setDirty();
		return true;
	}

	/** A player owner outside his room: where those he lets out come back to, his feet as the add-on tracked them. */
	public void rememberOwnerPosition(Entity owner) {
		RoomRecord record = getOrCreateForTurtle(owner.getUUID());
		String levelId = owner.level().dimension().location().toString();
		if (levelId.equals(record.turtleLevel()) && Double.valueOf(owner.getX()).equals(record.turtleX())
				&& Double.valueOf(owner.getY()).equals(record.turtleY()) && Double.valueOf(owner.getZ()).equals(record.turtleZ())) {
			return;
		}
		roomsByTurtle.put(record.turtleUuid(), new RoomRecord(record.turtleUuid(), record.roomId(), record.generated(),
				record.roomLevel(), record.roomSectionX(), record.roomSectionY(), record.roomSectionZ(), record.occupyingPlayer(),
				record.enteredEntities(), record.returnLevel(), record.returnX(), record.returnY(), record.returnZ(),
				levelId, owner.getX(), owner.getY(), owner.getZ()));
		setDirty();
	}

	/**
	 * A player has another UUID from now on. The room of the former one and all that goes with it is theirs; whatever was kept
	 * under the new one is kept under the former, so that going back to it brings that again.
	 */
	void playerGoesOnAs(UUID former, UUID now) {
		changePlaces(roomsByTurtle, former, now);
		roomsByTurtle.replaceAll((owner, room) -> room.of(owner).naming(former, now));
		changePlaces(markerByOwner, former, now);
		changePlaces(kidnappedByOwner, former, now);
		for (Kidnappings kidnapped : kidnappedByOwner.values()) {
			Integer ticks = kidnapped.ticksLeft.remove(former);
			if (ticks != null) kidnapped.ticksLeft.put(now, ticks);
			if (kidnapped.players.remove(former)) kidnapped.players.add(now);
		}
		changePlaces(queuedRoomWork, former, now);
		changePlaces(roomWorkRetryAfter, former, now);
		changePlaces(lockedRooms, former, now);
		changePlaces(retiringCopyRooms, former, now);
		setDirty();
	}

	private static <V> void changePlaces(Map<UUID, V> byOwner, UUID one, UUID other) {
		V ofOne = byOwner.remove(one);
		V ofOther = byOwner.remove(other);
		if (ofOne != null) byOwner.put(other, ofOne);
		if (ofOther != null) byOwner.put(one, ofOther);
	}

	private static void changePlaces(Set<UUID> owners, UUID one, UUID other) {
		boolean hadOne = owners.remove(one);
		boolean hadOther = owners.remove(other);
		if (hadOne) owners.add(other);
		if (hadOther) owners.add(one);
	}

	public RoomRecord getForTurtle(UUID turtleUuid) {
		return roomsByTurtle.get(turtleUuid);
	}

	/** The living entities in the owner's room now (armor stands left out), as the add-on's room service listed them. */
	public List<LivingEntity> roomOccupants(MinecraftServer server, UUID ownerUuid) {
		RoomRecord record = roomsByTurtle.get(ownerUuid);
		ServerLevel roomLevel = record != null ? findRoomLevel(server, record) : null;
		if (roomLevel == null || roomSection(record) == null && !record.generated()) {
			return List.of();
		}
		return roomLevel.getEntitiesOfClass(LivingEntity.class, roomBounds(record),
				entity -> !(entity instanceof ArmorStand) && entity.isAlive());
	}

	public boolean isInRoom(MinecraftServer server, UUID ownerUuid, Entity entity) {
		RoomRecord record = roomsByTurtle.get(ownerUuid);
		ServerLevel roomLevel = record != null ? findRoomLevel(server, record) : null;
		return roomLevel != null && entity.level() == roomLevel && roomBounds(record).contains(entity.position());
	}

	/** Sends one entity of the owner's room back out. */
	public boolean returnEntity(MinecraftServer server, UUID ownerUuid, Entity entity) {
		RoomRecord record = roomsByTurtle.get(ownerUuid);
		return record != null && returnEntityFromRoom(server, record, entity);
	}

	public void addKidnapped(UUID ownerUuid, UUID victimUuid, int ticks) {
		Kidnappings kidnapped = kidnappedByOwner.computeIfAbsent(ownerUuid, owner -> new Kidnappings());
		kidnapped.ticksLeft.put(victimUuid, ticks);
		kidnapped.holdTicksLeft = KIDNAP_HOLD_TICKS;
		setDirty();
	}

	public int kidnapTicksLeft(UUID ownerUuid, UUID victimUuid) {
		Kidnappings kidnapped = kidnappedByOwner.get(ownerUuid);
		Integer ticks = kidnapped != null ? kidnapped.ticksLeft.get(victimUuid) : null;
		return ticks != null ? ticks : 0;
	}

	/** Whether the record knows of somebody kidnapped in the owner's room whom nobody can reach, its land not loaded. */
	public boolean holdsUnreachedKidnapped(MinecraftServer server, UUID ownerUuid) {
		Kidnappings kidnapped = kidnappedByOwner.get(ownerUuid);
		RoomRecord room = roomsByTurtle.get(ownerUuid);
		return kidnapped != null && kidnapped.ticksLeft.keySet().stream().anyMatch(victim -> isNamedIn(room, victim)
				&& !kidnapped.players.contains(victim) && findLiveEntity(server, victim) == null);
	}

	public void endKidnapping(MinecraftServer server, UUID owner, UUID victim) {
		Entity inside = findLiveEntity(server, victim);
		if (inside != null && isInRoom(server, owner, inside) && returnEntity(server, owner, inside)) {
			if (pendingExits.containsKey(victim)) {
				addKidnapped(owner, victim, 1);
				return;
			}
			Kidnappings kidnapped = kidnappedByOwner.get(owner);
			if (kidnapped != null) {
				kidnapped.end(victim);
				if (kidnapped.ticksLeft.isEmpty()) forgetKidnapped(owner);
			}
			setDirty();
		}
		else if (inside == null && isNamedIn(roomsByTurtle.get(owner), victim)) addKidnapped(owner, victim, 1);
	}

	/**
	 * One tick of every kidnapping: whoever's time is up and is still in the room goes back. Alone in the room they are
	 * found only while its chunks are held, so these are held for them, and for nobody else in there. The time of a
	 * player who is away stands still, with nothing held.
	 */
	public void tickKidnapped(MinecraftServer server) {
		if (kidnappedByOwner.isEmpty()) {
			return;
		}
		for (UUID owner : List.copyOf(kidnappedByOwner.keySet())) {
			Kidnappings kidnapped = kidnappedByOwner.get(owner);
			if (isOwnerHere(server, owner, kidnapped)) {
				boolean needsRoom = false;
				for (UUID victim : List.copyOf(kidnapped.ticksLeft.keySet())) {
					needsRoom |= tickKidnapped(server, owner, kidnapped, victim);
				}
				if (needsRoom && kidnapped.holdTicksLeft > 0) holdRoom(server, owner, kidnapped);
				else kidnapped.letGoOfRoom();
			}
			else {
				kidnapped.letGoOfRoom();
				kidnapped.holdTicksLeft = KIDNAP_HOLD_TICKS;
			}
			if (kidnapped.ticksLeft.isEmpty()) {
				forgetKidnapped(owner);
			}
		}
		setDirty();
	}

	private boolean isOwnerHere(MinecraftServer server, UUID owner, Kidnappings kidnapped) {
		Entity body = findLiveEntity(server, owner);
		if (body != null && !(body instanceof Player)) kidnapped.ownedByCreature = true;
		// a creature never logs out: one that is gone leaves nobody in the room for good
		return body != null || kidnapped.ownedByCreature || server.getPlayerList().getPlayer(owner) != null
				|| retiringCopyRooms.contains(owner);
	}

	/** @return whether the room must stay loaded for this one: in it as far as the record knows, and soon to go back */
	private boolean tickKidnapped(MinecraftServer server, UUID owner, Kidnappings kidnapped, UUID victim) {
		Integer ticksLeft = kidnapped.ticksLeft.get(victim);
		if (ticksLeft == null) {
			return false;
		}
		RoomRecord room = roomsByTurtle.get(owner);
		boolean retiring = retiringCopyRooms.contains(owner);
		Entity body = findLiveEntity(server, victim);
		if (body instanceof Player) kidnapped.players.add(victim);
		// sent back another way or gone; a dead body would wait for its last ticks in a dimension without players
		if (!isNamedIn(room, victim) || !retiring && body instanceof LivingEntity living && living.isDeadOrDying()) {
			kidnapped.end(victim);
			return false;
		}
		boolean inRoom = body != null && isInRoom(server, owner, body);
		// a retired room has its own work for this, and a player who is not found is offline
		boolean needsRoom = !retiring && (inRoom || body == null && !kidnapped.players.contains(victim));
		if (ticksLeft > 1) {
			kidnapped.ticksLeft.put(victim, ticksLeft - 1);
			return needsRoom && ticksLeft - 1 <= MrPresidentPlayerRooms.KIDNAP_TICKS;
		}
		if (body == null) {
			return needsRoom;
		}
		if (inRoom && retiring) {
			if (findReturnTarget(server, room) != null) queueRoomWork(owner, RoomWorkKind.RETURN_RETIRED);
			return false;
		}
		if (inRoom) {
			if (!pendingExits.containsKey(victim)) returnEntity(server, owner, body);
			if (pendingExits.containsKey(victim)) return true;
		}
		kidnapped.end(victim);
		if (!inRoom && retiring) {
			// back online outside: the retired room waits for them no longer
			markEntityReturned(room, victim);
		}
		return false;
	}

	private void holdRoom(MinecraftServer server, UUID owner, Kidnappings kidnapped) {
		kidnapped.holdTicksLeft--;
		if (kidnapped.roomLease == null) {
			RoomRecord room = roomsByTurtle.get(owner);
			ServerLevel roomLevel = findRoomLevel(server, room);
			if (roomLevel != null) {
				kidnapped.roomLease = new RoomChunkLease(roomLevel, roomChunks(roomLowerCornerFor(room), 0));
			}
		}
	}

	private void forgetKidnapped(UUID owner) {
		Kidnappings kidnapped = kidnappedByOwner.remove(owner);
		if (kidnapped != null) kidnapped.letGoOfRoom();
	}

	private static boolean isNamedIn(@javax.annotation.Nullable RoomRecord room, UUID entityUuid) {
		return room != null && (entityUuid.equals(room.occupyingPlayer()) || room.enteredEntities().contains(entityUuid));
	}

	/** Whom one owner holds for a time, and the room's chunks while they are held for them. */
	private static final class Kidnappings {
		private final Map<UUID, Integer> ticksLeft = new HashMap<>();
		private final Set<UUID> players = new HashSet<>();
		private boolean ownedByCreature;
		// never saved
		private RoomChunkLease roomLease;
		private int holdTicksLeft = KIDNAP_HOLD_TICKS;

		private void end(UUID victim) {
			ticksLeft.remove(victim);
			players.remove(victim);
		}

		private void letGoOfRoom() {
			if (roomLease != null) {
				roomLease.close();
				roomLease = null;
			}
		}
	}

	public void setMarker(UUID ownerUuid, @javax.annotation.Nullable UUID markerUuid) {
		if (markerUuid == null ? markerByOwner.remove(ownerUuid) != null : !markerUuid.equals(markerByOwner.put(ownerUuid, markerUuid))) {
			setDirty();
		}
	}

	@javax.annotation.Nullable
	public UUID getMarker(UUID ownerUuid) {
		return markerByOwner.get(ownerUuid);
	}

	public RoomRecord findRoomByOccupant(UUID playerUuid) {
		for (RoomRecord record : roomsByTurtle.values()) {
			if (playerUuid.equals(record.occupyingPlayer())) {
				return record;
			}
		}
		return null;
	}

	public RoomRecord findRoomByEntity(UUID entityUuid) {
		for (RoomRecord record : roomsByTurtle.values()) {
			if (entityUuid.equals(record.occupyingPlayer()) || record.enteredEntities().contains(entityUuid)) {
				return record;
			}
		}
		return null;
	}

	public RoomRecord findRoomByBlockPos(BlockPos pos) {
		RoomSectionPos section = new RoomSectionPos(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
		for (RoomRecord record : roomsByTurtle.values()) {
			if (section.equals(roomSection(record))) {
				return record;
			}
		}
		return null;
	}

	/**
	 * Whether the entity is in a room now. Death, a command or another Stand takes somebody out without a return, so a
	 * record that names them while they stand elsewhere is put right here and keeps nobody out.
	 */
	private boolean isHeldInARoom(MinecraftServer server, Entity entity) {
		UUID id = entity.getUUID();
		for (RoomRecord record = findRoomByEntity(id); record != null; record = findRoomByEntity(id)) {
			if (isInRoom(server, record.turtleUuid(), entity)) {
				return true;
			}
			markEntityReturned(record, id);
		}
		return false;
	}

	/** The entity ended in the rooms' dimension (it died, an item was picked up): no record waits for its return. */
	void forgetEnded(Entity entity) {
		if (entity.level().dimension() != entryDimension) {
			return;
		}
		UUID id = entity.getUUID();
		for (RoomRecord record = findRoomByEntity(id); record != null; record = findRoomByEntity(id)) {
			markEntityReturned(record, id);
		}
	}

	public boolean enterRoom(ServerPlayer player, UUID turtleUuid) {
		if (isHeldInARoom(player.server, player)) {
			return false;
		}
		RoomRecord existing = roomsByTurtle.get(turtleUuid);
		if (existing == null || isClearingRoom(turtleUuid)) {
			return false;
		}
		ServerLevel roomLevel = findRoomLevelForEntry(player.server, existing);
		if (roomLevel == null) {
			roomUnavailable(player);
			return false;
		}
		existing = ensureRoomSectionAllocated(existing);
		double[] inside = roomInsidePosFor(existing);
		boolean generated = existing.generated();
		if (!generated) {
			generated = ensureRoomGenerated(roomLevel, existing);
		}
		if (!generated) {
			return false;
		}
		String roomLevelId = roomLevel.dimension().location().toString();
		String returnLevelId = player.level().dimension().location().toString();
		double returnX = player.getX();
		double returnY = player.getY();
		double returnZ = player.getZ();
		if (!teleportEntityToTarget(player, new ReturnTarget(roomLevel, roomLevelId, inside[0], inside[1], inside[2]))) {
			return false;
		}
		RoomRecord updated = new RoomRecord(
				existing.turtleUuid(),
				existing.roomId(),
				generated,
				roomLevelId,
				existing.roomSectionX(),
				existing.roomSectionY(),
				existing.roomSectionZ(),
				player.getUUID(),
				addEnteredEntity(existing.enteredEntities(), player.getUUID()),
				returnLevelId,
				returnX,
				returnY,
				returnZ,
				existing.turtleLevel(),
				existing.turtleX(),
				existing.turtleY(),
				existing.turtleZ());
		roomsByTurtle.put(turtleUuid, updated);
		setDirty();
		ModCriteriaTriggers.triggerMrPresidentRoomEntered(player);
		return true;
	}

	public boolean enterFallingTargets(ServerLevel level, CocoJumboTurtleEntity turtle, List<Entity> targets) {
		return enterTargets(level, turtle, targets);
	}

	public boolean enterTargets(ServerLevel level, CocoJumboTurtleEntity turtle, List<Entity> targets) {
		return enterTargets(level, turtle.getUUID(), targets);
	}

	/** Takes the targets into the room of its owner, a turtle or a player who holds Mr. President. */
	public boolean enterTargets(ServerLevel level, UUID ownerUuid, List<Entity> targets) {
		// before the record is read: this may put that very record right
		List<Entity> entering = targets.stream().filter(target -> !isHeldInARoom(level.getServer(), target)).toList();
		RoomRecord existing = roomsByTurtle.get(ownerUuid);
		if (existing == null || targets.isEmpty() || isClearingRoom(ownerUuid)) {
			return false;
		}
		ServerLevel roomLevel = findRoomLevelForEntry(level.getServer(), existing);
		if (roomLevel == null) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerUuid);
			if (owner != null) {
				roomUnavailable(owner);
			}
			else {
				for (Entity target : targets) {
					if (target instanceof ServerPlayer player) roomUnavailable(player);
				}
			}
			return false;
		}
		existing = ensureRoomSectionAllocated(existing);
		boolean generated = existing.generated();
		if (!generated) {
			generated = ensureRoomGenerated(roomLevel, existing);
		}
		if (!generated) {
			return false;
		}
		double[] inside = roomInsidePosFor(existing);
		String roomLevelId = roomLevel.dimension().location().toString();
		List<UUID> enteredEntities = existing.enteredEntities();
		UUID occupyingPlayer = existing.occupyingPlayer();
		boolean changed = generated != existing.generated() || !roomLevelId.equals(existing.roomLevel());
		for (Entity target : entering) {
			if (!teleportEntityToTarget(target, new ReturnTarget(roomLevel, roomLevelId, inside[0], inside[1], inside[2]))) {
				continue;
			}
			if (occupyingPlayer == null && target instanceof ServerPlayer player) {
				occupyingPlayer = player.getUUID();
			}
			enteredEntities = addEnteredEntity(enteredEntities, target.getUUID());
			if (target instanceof ServerPlayer player) {
				ModCriteriaTriggers.triggerMrPresidentRoomEntered(player);
			}
			changed = true;
		}
		if (!changed) {
			return false;
		}
		RoomRecord updated = new RoomRecord(
				existing.turtleUuid(),
				existing.roomId(),
				generated,
				roomLevelId,
				existing.roomSectionX(),
				existing.roomSectionY(),
				existing.roomSectionZ(),
				occupyingPlayer,
				enteredEntities,
				existing.returnLevel(),
				existing.returnX(),
				existing.returnY(),
				existing.returnZ(),
				existing.turtleLevel(),
				existing.turtleX(),
				existing.turtleY(),
				existing.turtleZ());
		roomsByTurtle.put(existing.turtleUuid(), updated);
		setDirty();
		return true;
	}

	public boolean returnFromRoom(ServerPlayer player) {
		RoomRecord record = findRoomByEntity(player.getUUID());
		if (record == null) {
			return false;
		}
		return returnPlayerFromRecord(player, record);
	}

	public boolean returnFromRoom(ServerPlayer player, BlockPos roomBlockPos) {
		RoomRecord record = findRoomByBlockPos(roomBlockPos);
		if (record == null) {
			record = findRoomByEntity(player.getUUID());
		}
		if (record == null) {
			return false;
		}
		return returnPlayerFromRecord(player, record);
	}

	private boolean returnPlayerFromRecord(ServerPlayer player, RoomRecord record) {
		return returnEntityFromRoom(player.server, record, player);
	}

	public boolean ejectLockedRoom(MinecraftServer server, UUID turtleUuid) {
		return queueRoomWork(turtleUuid, RoomWorkKind.EJECT_LOCKED);
	}

	public boolean tickRoomLockState(MinecraftServer server, UUID turtleUuid, boolean roomLocked) {
		if (!roomLocked) {
			lockedRooms.remove(turtleUuid);
			if (queuedRoomWork.remove(turtleUuid, RoomWorkKind.EJECT_LOCKED)) {
				roomWorkRetryAfter.remove(turtleUuid);
				setDirty();
			}
			return false;
		}
		if (!lockedRooms.add(turtleUuid)) {
			return false;
		}
		return ejectLockedRoom(server, turtleUuid);
	}

	public boolean checkRoomWallsAdvancement(ServerPlayer player) {
		RoomRecord record = findRoomByEntity(player.getUUID());
		if (record == null) {
			return false;
		}
		BlockPos lowerCorner = roomLowerCornerFor(record);
		if (chunksReady(player.serverLevel(), roomChunks(lowerCorner, 0)) && hasDecoratedRoomWalls(player.level(), lowerCorner)) {
			ModCriteriaTriggers.triggerMrPresidentRoomWalls(player);
			return true;
		}
		return false;
	}

	void expelRoom(MinecraftServer server, UUID owner, boolean includeOwner) {
		RoomRecord record = roomsByTurtle.get(owner);
		if (record == null) {
			return;
		}
		RoomWorkKind kind = includeOwner ? RoomWorkKind.EXPEL_ALL : RoomWorkKind.EXPEL_GUESTS;
		ServerLevel roomLevel = findRoomLevel(server, record);
		List<ChunkPos> footprint = roomChunks(roomLowerCornerFor(record), 0);
		if (roomLevel == null || !chunksReady(roomLevel, footprint)) {
			queueRoomWork(owner, kind);
			return;
		}
		Set<Entity> occupants = collectRoomEntities(server, record, entity -> kind.includes(owner, entity));
		ReturnTarget target = findReturnTarget(server, record);
		if (target != null && !chunksReady(target.level(), returnChunks(target, occupants))) {
			queueRoomWork(owner, kind);
			return;
		}
		returnRoomEntities(server, record, kind, target, occupants);
		if (footprint.stream().anyMatch(chunk -> !roomLevel.areEntitiesLoaded(chunk.toLong()))) {
			queueRoomWork(owner, kind);
		}
	}

	/** Schedules the room's block cleanup and evacuation. */
	public boolean cleanupRoomForTurtle(MinecraftServer server, UUID turtleUuid) {
		return queueRoomWork(turtleUuid, RoomWorkKind.CLEAR);
	}

	public void retireLifeformCopyRoom(MinecraftServer server, UUID owner) {
		// Copy expiry can run while the chunk source is adding entities.
		queueRoomWork(owner, RoomWorkKind.RETIRE_COPY);
	}

	private boolean queueRoomWork(UUID owner, RoomWorkKind kind) {
		if (!roomsByTurtle.containsKey(owner)) return false;
		RoomWorkKind previous = queuedRoomWork.get(owner);
		if (previous == null || kind.ordinal() > previous.ordinal()) {
			queuedRoomWork.put(owner, kind);
			roomWorkRetryAfter.remove(owner);
			setDirty();
		}
		return true;
	}

	private boolean isClearingRoom(UUID owner) {
		RoomWorkKind kind = queuedRoomWork.get(owner);
		return kind != null && kind.clearsBlocks();
	}

	void tickRoomWork(MinecraftServer server) {
		tickRoomWork(server, server.getTickCount());
	}

	void tickRoomWork(MinecraftServer server, long tick) {
		finishExits(server);
		if (activeRoomWork != null && !activeRoomWork.stillQueued()) stopActiveRoomWork();
		if (activeRoomWork == null) startNextRoomWork(server, tick);
		ActiveRoomWork work = activeRoomWork;
		if (work == null) return;

		try {
			switch (work.advance(server)) {
				case WORKING -> work.lastProgress = tick;
				case WAITING -> {
					if (work.loadingAdvanced()) work.lastProgress = tick;
					else if (tick - work.lastProgress >= ROOM_WORK_WAIT_TICKS) deferRoomWork(work, tick);
				}
				case DONE -> {
					queuedRoomWork.remove(work.owner, work.kind);
					roomWorkRetryAfter.remove(work.owner);
					if (work.kind == RoomWorkKind.RETIRE_COPY) {
						RoomRecord remaining = roomsByTurtle.get(work.owner);
						if (remaining != null) {
							retiringCopyRooms.add(work.owner);
							remaining.enteredEntities().forEach(victim -> addKidnapped(work.owner, victim, 1));
							if (remaining.occupyingPlayer() != null) addKidnapped(work.owner, remaining.occupyingPlayer(), 1);
							finishCopyRoomRetirement(remaining);
						}
					}
					setDirty();
					stopActiveRoomWork();
				}
			}
		}
		catch (RuntimeException error) {
			deferRoomWork(work, tick);
			JojoMod.LOGGER.error("Mr. President room work failed for {}", work.owner, error);
		}
	}

	private void startNextRoomWork(MinecraftServer server, long tick) {
		var queued = queuedRoomWork.entrySet().iterator();
		while (queued.hasNext()) {
			var request = queued.next();
			UUID owner = request.getKey();
			RoomRecord room = roomsByTurtle.get(owner);
			if (room == null) {
				queued.remove();
				roomWorkRetryAfter.remove(owner);
				setDirty();
			}
			else if (tick >= roomWorkRetryAfter.getOrDefault(owner, Long.MIN_VALUE)) {
				activeRoomWork = new ActiveRoomWork(room, request.getValue(), tick, findRoomLevel(server, room));
				return;
			}
		}
	}

	private void deferRoomWork(ActiveRoomWork work, long tick) {
		roomWorkRetryAfter.put(work.owner, tick + ROOM_WORK_WAIT_TICKS);
		stopActiveRoomWork();
	}

	void stopRoomWork() {
		pendingExits.values().forEach(exit -> exit.lease().close());
		pendingExits.clear();
		kidnappedByOwner.values().forEach(Kidnappings::letGoOfRoom);
		stopActiveRoomWork();
	}

	private void stopActiveRoomWork() {
		if (activeRoomWork != null) {
			activeRoomWork.close();
			activeRoomWork = null;
		}
	}

	private void finishCopyRoomRetirement(RoomRecord room) {
		UUID owner = room.turtleUuid();
		if (!isClearingRoom(owner) && room.enteredEntities().isEmpty() && room.occupyingPlayer() == null
				&& retiringCopyRooms.remove(owner)) {
			roomsByTurtle.remove(owner);
			lockedRooms.remove(owner);
			forgetKidnapped(owner);
			markerByOwner.remove(owner);
			setDirty();
		}
	}

	private void returnRoomEntities(MinecraftServer server, RoomRecord record, RoomWorkKind kind, ReturnTarget target,
			Iterable<Entity> entities) {
		for (Entity entity : entities) {
			RoomRecord current = roomsByTurtle.get(record.turtleUuid());
			if (current == null) {
				break;
			}
			returnRoomEntity(server, current, kind, target, entity);
		}
	}

	private void returnRoomEntity(MinecraftServer server, RoomRecord record, RoomWorkKind kind, ReturnTarget target, Entity entity) {
		if (entity.isRemoved()) return;
		boolean inRoom = isInRoom(server, record.turtleUuid(), entity);
		UUID id = entity.getUUID();
		if (!inRoom && !id.equals(record.occupyingPlayer()) && !record.enteredEntities().contains(id)) return;
		if (kind == RoomWorkKind.EXPEL_ALL || kind == RoomWorkKind.EXPEL_GUESTS) {
			if (!inRoom) return;
			MrPresidentPlayerRooms.entityFx(entity);
		}
		// as 1.16.5: whoever already left the rooms' dimension some other way is not fetched from where they are
		if (!inRoom && entity.level() != findRoomLevel(server, record)) {
			markEntityReturned(record, id);
			return;
		}
		returnEntityFromRoom(server, record, entity, target);
	}

	private Set<Entity> collectRoomEntities(MinecraftServer server, RoomRecord record, Predicate<Entity> filter) {
		Set<Entity> entities = new HashSet<>();
		for (UUID entityId : record.enteredEntities()) {
			Entity entity = findLiveEntity(server, entityId);
			if (entity != null && filter.test(entity)) {
				entities.add(entity);
			}
		}
		ServerLevel roomLevel = findRoomLevel(server, record);
		if (roomLevel != null) {
			entities.addAll(roomLevel.getEntities((Entity) null, roomBounds(record),
					entity -> TargetContacts.owner(entity) == entity && filter.test(entity)));
		}
		return entities;
	}

	private boolean returnEntityFromRoom(MinecraftServer server, RoomRecord record, Entity entity) {
		ReturnTarget target = findReturnTarget(server, record);
		// An individual exit, unlike Empty Room, has no room job holding the outside open.
		if (target != null && entity instanceof LivingEntity) {
			AABB box = exitSize(entity).makeBoundingBox(target.x(), target.y(), target.z());
			if (!FinishedChunks.areReadyForCollision(target.level(), BlockPos.containing(box.minX, box.minY, box.minZ),
					BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
				pendingExits.computeIfAbsent(entity.getUUID(), id -> new PendingExit(record.turtleUuid(), record.roomId(),
						target, new RoomChunkLease(target.level(), returnChunks(target, List.of(entity)))));
				return true;
			}
		}
		return returnEntityFromRoom(server, record, entity, target);
	}

	private record PendingExit(UUID owner, UUID room, ReturnTarget target, RoomChunkLease lease) {}

	private void finishExits(MinecraftServer server) {
		for (UUID id : List.copyOf(pendingExits.keySet())) {
			PendingExit exit = pendingExits.get(id);
			RoomRecord room = roomsByTurtle.get(exit.owner());
			Entity body = findLiveEntity(server, id);
			boolean inside = room != null && room.roomId().equals(exit.room()) && body != null && isInRoom(server, exit.owner(), body);
			if (inside && !exit.lease().ready()) continue;
			pendingExits.remove(id);
			try (RoomChunkLease lease = exit.lease()) {
				if (inside) returnEntityFromRoom(server, room, body, exit.target());
			}
		}
	}

	private boolean returnEntityFromRoom(MinecraftServer server, RoomRecord record, Entity entity, ReturnTarget base) {
		ReturnTarget target = besideOwner(server, record, entity, base);
		if (target == null || !teleportEntityToTarget(entity, target)) {
			return false;
		}
		markEntityReturned(record, entity.getUUID());
		return true;
	}

	/** Keep a clear shell landing. A player's guests prefer a spot beside him to sharing the only dry floor. */
	private static ReturnTarget besideOwner(MinecraftServer server, RoomRecord record, Entity entity, ReturnTarget target) {
		if (target == null || !(entity instanceof LivingEntity)) return target;
		Entity owner = findLiveTurtle(server, record.turtleUuid());
		Vec3 center = new Vec3(target.x(), target.y(), target.z());
		if (owner instanceof CocoJumboTurtleEntity) {
			AABB box = exitSize(entity).makeBoundingBox(center);
			if (StandingPlaces.withinBounds(target.level(), box, center.y) && target.level().noBlockCollision(entity, box)) {
				return target;
			}
		}
		Entity avoid = owner instanceof Player && owner != entity && owner.level() == target.level() ? owner : null;
		Vec3 spot = freeStandingSpotNear(target.level(), entity, center, avoid);
		if (spot == null) return spawnTarget(server, entity);
		return new ReturnTarget(target.level(), target.levelId(), spot.x, spot.y, spot.z);
	}

	private static ReturnTarget spawnTarget(MinecraftServer server, Entity entity) {
		ServerLevel level = server.overworld();
		Vec3 spot = freeStandingSpotNear(level, entity, Vec3.atBottomCenterOf(level.getSharedSpawnPos()), null);
		return spot == null ? null : new ReturnTarget(level, level.dimension().location().toString(), spot.x, spot.y, spot.z);
	}

	private static final int FREE_SPOT_RADIUS = 3;

	private static EntityDimensions exitSize(Entity entity) {
		return entity.getDimensions(entity instanceof Player ? Pose.STANDING : entity.getPose());
	}

	/** Prefer an unoccupied floor, then share a dry place. Null means even the old exit would put the body in a wall. */
	@javax.annotation.Nullable
	public static Vec3 freeStandingSpotNear(ServerLevel level, Entity entity, Vec3 center, @javax.annotation.Nullable Entity avoid) {
		EntityDimensions size = exitSize(entity);
		if (avoid != null) {
			Vec3 beside = StandingPlaces.find(level, entity, size, center, center.y, FREE_SPOT_RADIUS, 1, 1, feet -> {
				AABB box = size.makeBoundingBox(feet);
				return !avoid.getBoundingBox().intersects(box) && level.getEntities(entity, box,
						other -> other instanceof LivingEntity && other.isAlive() && !other.isSpectator()).isEmpty();
			});
			if (beside != null) return beside;
		}
		Vec3 spot = StandingPlaces.find(level, entity, size, center, center.y, FREE_SPOT_RADIUS, FREE_SPOT_RADIUS, FREE_SPOT_RADIUS);
		if (spot != null) return spot;
		if (StandingPlaces.freeWithoutLava(level, entity, size, center, center.y)) return center;
		// A wall or a pool of lava can fill the entire entrance.
		int y = Mth.floor(center.y);
		spot = StandingPlaces.find(level, entity, size, center, center.y, FREE_SPOT_RADIUS,
				Math.max(0, y - level.getMinBuildHeight()), Math.max(0, StandingPlaces.ceiling(level, center.y) - y));
		if (spot != null) return spot;
		AABB box = size.makeBoundingBox(center);
		return StandingPlaces.withinBounds(level, box, center.y) && level.noBlockCollision(entity, box) ? center : null;
	}

	private void markEntityReturned(RoomRecord record, UUID entityUuid) {
		boolean wasOccupyingPlayer = entityUuid.equals(record.occupyingPlayer());
		RoomRecord updated = new RoomRecord(
				record.turtleUuid(),
				record.roomId(),
				record.generated(),
				record.roomLevel(),
				record.roomSectionX(),
				record.roomSectionY(),
				record.roomSectionZ(),
				wasOccupyingPlayer ? null : record.occupyingPlayer(),
				removeEnteredEntity(record.enteredEntities(), entityUuid),
				wasOccupyingPlayer ? null : record.returnLevel(),
				wasOccupyingPlayer ? null : record.returnX(),
				wasOccupyingPlayer ? null : record.returnY(),
				wasOccupyingPlayer ? null : record.returnZ(),
				record.turtleLevel(),
				record.turtleX(),
				record.turtleY(),
				record.turtleZ());
		roomsByTurtle.put(record.turtleUuid(), updated);
		finishCopyRoomRetirement(updated);
		setDirty();
	}

	private static List<ChunkPos> roomChunks(BlockPos corner, int border) {
		return chunkRange(corner.getX() - border, corner.getZ() - border,
				corner.getX() + ROOM_EDGE - 1 + border, corner.getZ() + ROOM_EDGE - 1 + border);
	}

	private static List<ChunkPos> chunkRange(int minX, int minZ, int maxX, int maxZ) {
		List<ChunkPos> chunks = new ArrayList<>();
		for (int x = minX >> 4; x <= maxX >> 4; x++) {
			for (int z = minZ >> 4; z <= maxZ >> 4; z++) chunks.add(new ChunkPos(x, z));
		}
		return chunks;
	}

	private static List<ChunkPos> returnChunks(ReturnTarget target, Iterable<Entity> entities) {
		double halfWidth = 0;
		for (Entity entity : entities) {
			if (entity instanceof LivingEntity) halfWidth = Math.max(halfWidth, exitSize(entity).width() / 2.0D);
		}
		BlockPos at = BlockPos.containing(target.x(), target.y(), target.z());
		int radius = halfWidth == 0 ? 0 : FREE_SPOT_RADIUS + Mth.ceil(halfWidth) + 1;
		return chunkRange(at.getX() - radius, at.getZ() - radius, at.getX() + radius, at.getZ() + radius);
	}

	private static boolean chunksReady(ServerLevel level, List<ChunkPos> chunks) {
		return chunks.stream().allMatch(chunk -> level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null);
	}

	private enum RoomWorkKind {
		EJECT_LOCKED, EXPEL_GUESTS, EXPEL_ALL, RETURN_RETIRED, CLEAR, RETIRE_COPY;

		static RoomWorkKind fromSavedName(String name) {
			for (RoomWorkKind kind : values()) {
				if (kind.name().equals(name)) return kind;
			}
			return null;
		}

		boolean clearsBlocks() {
			return this == CLEAR || this == RETIRE_COPY;
		}

		boolean includes(UUID owner, Entity entity) {
			return switch (this) {
				case EJECT_LOCKED -> entity instanceof LivingEntity && !(entity instanceof ArmorStand);
				case EXPEL_GUESTS, EXPEL_ALL -> entity instanceof LivingEntity && !(entity instanceof ArmorStand)
						&& entity.isAlive() && (this == EXPEL_ALL || !entity.getUUID().equals(owner));
				case RETURN_RETIRED, CLEAR, RETIRE_COPY -> true;
			};
		}
	}

	private enum WorkStep { WAITING, WORKING, DONE }

	private final class ActiveRoomWork implements AutoCloseable {
		private final UUID owner;
		private final UUID roomId;
		private final boolean generated;
		private final RoomWorkKind kind;
		private final ServerLevel roomLevel;
		private final BlockPos lowerCorner;
		private final List<ChunkPos> footprint;
		private final RoomChunkLease roomLease;
		private RoomChunkLease returnLease;
		private ReturnTarget target;
		private List<Entity> returning;
		private int blockCursor;
		private int entityCursor;
		private int bestLoadProgress;
		private long lastProgress;

		ActiveRoomWork(RoomRecord room, RoomWorkKind kind, long tick, ServerLevel roomLevel) {
			owner = room.turtleUuid();
			roomId = room.roomId();
			generated = room.generated();
			this.kind = kind;
			this.roomLevel = roomLevel;
			lastProgress = tick;
			lowerCorner = roomLowerCornerFor(room);
			footprint = room.generated() && roomLevel != null ? roomChunks(lowerCorner, 0) : List.of();
			// Normal block destruction also reads neighbors across the room's edge.
			roomLease = footprint.isEmpty() ? null
					: new RoomChunkLease(roomLevel, kind.clearsBlocks() ? roomChunks(lowerCorner, 1) : footprint);
		}

		boolean stillQueued() {
			RoomRecord room = roomsByTurtle.get(owner);
			return room != null && room.roomId().equals(roomId) && room.generated() == generated && queuedRoomWork.get(owner) == kind;
		}

		// Dropping the only ticket can cancel generation. Count completed stages, not time spent
		// with a pending future, so stalled loads still yield the worker and release both leases.
		boolean loadingAdvanced() {
			int progress = roomLease == null ? 0 : roomLease.completedStages();
			for (ChunkPos chunk : footprint) {
				if (roomLevel.areEntitiesLoaded(chunk.toLong())) progress++;
			}
			if (returnLease != null) progress += returnLease.completedStages();
			if (progress <= bestLoadProgress) return false;
			bestLoadProgress = progress;
			return true;
		}

		WorkStep advance(MinecraftServer server) {
			RoomRecord room = roomsByTurtle.get(owner);
			if ((room.generated() && roomLease == null) || (roomLease != null
					&& (!roomLease.ready() || footprint.stream().anyMatch(chunk -> !roomLevel.areEntitiesLoaded(chunk.toLong()))))) {
				return WorkStep.WAITING;
			}
			if (kind.clearsBlocks() && roomLease != null && blockCursor < ROOM_VOLUME) {
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
				int end = Math.min(ROOM_VOLUME, blockCursor + BLOCKS_PER_TICK);
				while (blockCursor < end) {
					int x = blockCursor / (ROOM_EDGE * ROOM_EDGE);
					int y = blockCursor / ROOM_EDGE % ROOM_EDGE;
					int z = blockCursor % ROOM_EDGE;
					pos.setWithOffset(lowerCorner, x, y, z);
					var chunk = roomLevel.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
					if (chunk == null) return WorkStep.WAITING;
					BlockState state = chunk.getBlockState(pos);
					// The shell is unbreakable and drops nothing, as 1.16's: only this work takes it down. What guests
					// built comes back as drops; the unbreakable gems stay.
					if (state.is(ModBlocks.COCO_JUMBO_SHELL.get())) {
						JojoModUtil.destroyBlock(roomLevel, pos, false, null);
					}
					else if (!state.isAir() && state.getDestroySpeed(roomLevel, pos) >= 0.0F) {
						JojoModUtil.destroyBlock(roomLevel, pos, true, null);
					}
					blockCursor++;
				}
				return WorkStep.WORKING;
			}
			if (returning == null) {
				returning = new ArrayList<>(collectRoomEntities(server, room, entity -> kind.includes(owner, entity)));
				target = findReturnTarget(server, room);
				if (target != null && !returning.isEmpty()) {
					returnLease = new RoomChunkLease(target.level(), returnChunks(target, returning));
				}
			}
			if (returnLease != null && !returnLease.ready()) return WorkStep.WAITING;
			int end = Math.min(returning.size(), entityCursor + RETURNS_PER_TICK);
			while (entityCursor < end) {
				RoomRecord current = roomsByTurtle.get(owner);
				if (current == null) return WorkStep.DONE;
				returnRoomEntity(server, current, kind, target, returning.get(entityCursor++));
			}
			return entityCursor == returning.size() ? WorkStep.DONE : WorkStep.WORKING;
		}

		@Override
		public void close() {
			if (roomLease != null) roomLease.close();
			if (returnLease != null) returnLease.close();
		}
	}

	private static final class RoomChunkLease implements AutoCloseable {
		private final UUID ticket = UUID.randomUUID();
		private final ServerLevel level;
		private final List<ChunkPos> chunks;

		RoomChunkLease(ServerLevel level, List<ChunkPos> chunks) {
			this.level = level;
			this.chunks = chunks;
			for (ChunkPos chunk : chunks) level.getChunkSource().addRegionTicket(ROOM_WORK_TICKET, chunk, ENTITY_TICKET_RADIUS, ticket);
		}

		boolean ready() {
			return chunksReady(level, chunks);
		}

		int completedStages() {
			int stages = 0;
			var map = level.getChunkSource().chunkMap;
			for (ChunkPos chunk : chunks) {
				var holder = map.getVisibleChunkIfPresent(chunk.toLong());
				var status = holder == null ? null : holder.getLatestStatus();
				if (status != null) stages += status.getIndex() + 1;
			}
			return stages;
		}

		@Override
		public void close() {
			for (ChunkPos chunk : chunks) level.getChunkSource().removeRegionTicket(ROOM_WORK_TICKET, chunk, ENTITY_TICKET_RADIUS, ticket);
		}
	}

	private static boolean hasDecoratedRoomWalls(Level level, BlockPos lowerCorner) {
		for (BlockPos offset : WALL_OFFSETS) {
			BlockState blockState = level.getBlockState(lowerCorner.offset(offset));
			if (blockState.isAir()) {
				return false;
			}
		}
		for (BlockPos offset : CEILING_OFFSETS) {
			BlockPos pos = lowerCorner.offset(offset);
			BlockState blockState = level.getBlockState(pos);
			if (blockState.isAir() && !level.getBlockState(pos.above()).is(ModBlocks.MR_PRESIDENT_EXIT.get())) {
				return false;
			}
		}
		return true;
	}

	private static BlockPos roomLowerCornerFor(UUID roomId) {
		double[] inside = roomInsidePosFor(roomId);
		return new BlockPos(
				(int) Math.floor(inside[0]) - ROOM_ENTER_X_OFFSET,
				(int) Math.floor(inside[1]) - ROOM_ENTER_Y_OFFSET,
				(int) Math.floor(inside[2]) - ROOM_ENTER_Z_OFFSET);
	}

	private static BlockPos roomLowerCornerFor(RoomRecord record) {
		RoomSectionPos section = roomSection(record);
		if (section != null) {
			return section.blockPosition();
		}
		return roomLowerCornerFor(record.roomId());
	}

	private static AABB roomBounds(UUID roomId) {
		BlockPos lowerCorner = roomLowerCornerFor(roomId);
		return new AABB(
				lowerCorner.getX(), lowerCorner.getY(), lowerCorner.getZ(),
				lowerCorner.getX() + 16, lowerCorner.getY() + 16, lowerCorner.getZ() + 16);
	}

	private static AABB roomBounds(RoomRecord record) {
		BlockPos lowerCorner = roomLowerCornerFor(record);
		return new AABB(
				lowerCorner.getX(), lowerCorner.getY(), lowerCorner.getZ(),
				lowerCorner.getX() + 16, lowerCorner.getY() + 16, lowerCorner.getZ() + 16);
	}

	private static double[] roomInsidePosFor(UUID roomId) {
		long hi = roomId.getMostSignificantBits();
		long lo = roomId.getLeastSignificantBits();
		double rx = (((hi & 0xFFFFL) - 0x8000L) * 16.0D);
		double rz = (((lo & 0xFFFFL) - 0x8000L) * 16.0D);
		return new double[] { rx, ROOM_INSIDE_Y, rz };
	}

	private static double[] roomInsidePosFor(RoomRecord record) {
		RoomSectionPos section = roomSection(record);
		if (section != null) {
			return new double[] {
					(section.x() << 4) + ROOM_ENTER_X_OFFSET,
					(section.y() << 4) + ROOM_ENTER_Y_OFFSET,
					(section.z() << 4) + ROOM_ENTER_Z_OFFSET };
		}
		return roomInsidePosFor(record.roomId());
	}

	private static boolean ensureRoomGenerated(ServerLevel level, RoomRecord record) {
		BlockPos lowerCorner = roomLowerCornerFor(record);
		boolean placed = placeRoomTemplate(level, ROOM_TEMPLATE, lowerCorner);
		// the add-on furnished the rooms of players who hold Mr. President, not the turtles'
		if (placed && level.getServer() != null && level.getServer().getPlayerList().getPlayer(record.turtleUuid()) != null) {
			MrPresidentRoomFurnisher.furnish(level, lowerCorner);
		}
		return placed;
	}

	// False (and nothing placed) when the template is missing or empty.
	public static boolean placeRoomTemplate(ServerLevel level, ResourceLocation templateId, BlockPos lowerCorner) {
		StructureTemplate template = level.getStructureManager().get(templateId).orElse(null);
		if (template == null || template.getSize().getX() <= 0 || template.getSize().getY() <= 0 || template.getSize().getZ() <= 0) {
			// Missing template: never place anyone in a room without the gem exit.
			JojoMod.LOGGER.error("Mr. President room template {} is missing or empty; room entry refused", templateId);
			return false;
		}
		StructurePlaceSettings settings = new StructurePlaceSettings()
				.addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
		return template.placeInWorld(level, lowerCorner, lowerCorner, settings, level.getRandom(), 2);
	}

	private static ReturnTarget findReturnTarget(MinecraftServer server, RoomRecord record) {
		Entity turtle = findLiveTurtle(server, record.turtleUuid());
		// a player owner inside a room sends nobody into it: they go where he went in
		if (turtle != null && turtle.level() instanceof ServerLevel level && level.dimension() != ModDimensions.MR_PRESIDENT) {
			double y = turtle instanceof CocoJumboTurtleEntity ? turtle.getY(1.0D) : turtle.getY();
			return new ReturnTarget(level, level.dimension().location().toString(), turtle.getX(), y, turtle.getZ());
		}
		if (record.turtleLevel() != null && record.turtleX() != null && record.turtleY() != null && record.turtleZ() != null) {
			ServerLevel level = findLevelById(server, record.turtleLevel());
			if (level != null) {
				return new ReturnTarget(level, record.turtleLevel(), record.turtleX(), record.turtleY(), record.turtleZ());
			}
		}
		if (record.returnLevel() != null && record.returnX() != null && record.returnY() != null && record.returnZ() != null) {
			ServerLevel level = findLevelById(server, record.returnLevel());
			if (level != null) {
				return new ReturnTarget(level, record.returnLevel(), record.returnX(), record.returnY(), record.returnZ());
			}
		}
		return null;
	}

	private static ServerLevel findLevelById(MinecraftServer server, String levelId) {
		ResourceLocation location = ResourceLocation.parse(levelId);
		ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, location);
		return server.getLevel(key);
	}

	private static boolean teleportEntityToTarget(Entity entity, ReturnTarget target) {
		// A dimension transfer reconstructs the entity by type. A limb shares the type of its whole body.
		if (TargetContacts.owner(entity) != entity) return false;
		return entity.teleportTo(target.level(), target.x(), target.y(), target.z(), Set.of(), entity.getYRot(), entity.getXRot());
	}

	private static Entity findLiveTurtle(MinecraftServer server, UUID turtleUuid) {
		return findLiveEntity(server, turtleUuid);
	}

	private static Entity findLiveEntity(MinecraftServer server, UUID entityUuid) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(entityUuid);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	private static ServerLevel findRoomLevel(MinecraftServer server, RoomRecord record) {
		if (record.roomLevel() != null) {
			for (ServerLevel level : server.getAllLevels()) {
				if (record.roomLevel().equals(level.dimension().location().toString())) {
					return level;
				}
			}
		}
		for (UUID entityId : record.enteredEntities()) {
			Entity entity = findLiveEntity(server, entityId);
			if (entity != null && entity.level() instanceof ServerLevel level) {
				return level;
			}
		}
		if (record.generated()) {
			ServerLevel legacyLevel = findFirstExistingLevel(server, record.turtleLevel(), record.returnLevel());
			if (legacyLevel != null) {
				return legacyLevel;
			}
		}
		return null;
	}

	private static ServerLevel findFirstExistingLevel(MinecraftServer server, String... levelIds) {
		for (String levelId : levelIds) {
			if (levelId != null) {
				ServerLevel level = findLevelById(server, levelId);
				if (level != null) {
					return level;
				}
			}
		}
		return null;
	}

	private static void roomUnavailable(ServerPlayer player) {
		player.displayClientMessage(Component.translatable("jojo.message.action_condition.mr_president_room_unavailable"), true);
	}

	private ServerLevel findRoomLevelForEntry(MinecraftServer server, RoomRecord record) {
		ServerLevel roomLevel = server.getLevel(entryDimension);
		if (roomLevel == null) return null;
		// Never treat a room saved in another dimension as generated here. Exits still use the legacy lookup.
		if (record.roomLevel() != null) {
			return record.roomLevel().equals(roomLevel.dimension().location().toString()) ? roomLevel : null;
		}
		if (record.generated() && findRoomLevel(server, record) != roomLevel) return null;
		return roomLevel;
	}

	private RoomRecord ensureRoomSectionAllocated(RoomRecord record) {
		if (roomSection(record) != null || record.generated()) {
			return record;
		}
		RoomSectionPos pos = posForNewRoom();
		RoomRecord updated = new RoomRecord(
				record.turtleUuid(),
				record.roomId(),
				record.generated(),
				record.roomLevel(),
				pos.x(),
				pos.y(),
				pos.z(),
				record.occupyingPlayer(),
				record.enteredEntities(),
				record.returnLevel(),
				record.returnX(),
				record.returnY(),
				record.returnZ(),
				record.turtleLevel(),
				record.turtleX(),
				record.turtleY(),
				record.turtleZ());
		roomsByTurtle.put(record.turtleUuid(), updated);
		setDirty();
		return updated;
	}

	private RoomSectionPos posForNewRoom() {
		int x = 0;
		int y = 0;
		int z = 0;
		int ring = 0;

		RoomSectionPos pos = new RoomSectionPos(x, y, z);
		while (isRoomSectionAllocated(pos)) {
			if (y < 15) {
				y++;
			}
			else {
				y = 0;
				if (x == ring) {
					ring++;
					x = ring - 1;
					z = 1;
				}
				else if (z == ring) {
					z--;
					x = -1;
				}
				else if (x == -ring) {
					x++;
					z = -1;
				}
				else if (z == -ring) {
					z++;
					x = 1;
				}
				else if (x > 0 && z > 0) {
					x--;
					z++;
				}
				else if (x < 0 && z > 0) {
					x--;
					z--;
				}
				else if (x < 0 && z < 0) {
					x++;
					z--;
				}
				else if (x > 0 && z < 0) {
					x++;
					z++;
				}
				else {
					throw new IllegalStateException("Unexpected Mr President room allocation state");
				}
			}
			pos = new RoomSectionPos(x, y, z);
		}
		return pos;
	}

	private boolean isRoomSectionAllocated(RoomSectionPos pos) {
		for (RoomRecord record : roomsByTurtle.values()) {
			if (pos.equals(roomSection(record))) {
				return true;
			}
		}
		return false;
	}

	private static RoomSectionPos roomSection(RoomRecord record) {
		if (record.roomSectionX() != null && record.roomSectionY() != null && record.roomSectionZ() != null) {
			return new RoomSectionPos(record.roomSectionX(), record.roomSectionY(), record.roomSectionZ());
		}
		return null;
	}

	private static List<UUID> addEnteredEntity(List<UUID> enteredEntities, UUID entityUuid) {
		if (enteredEntities.contains(entityUuid)) {
			return enteredEntities;
		}
		List<UUID> updated = new ArrayList<>(enteredEntities);
		updated.add(entityUuid);
		return updated;
	}

	private static List<UUID> removeEnteredEntity(List<UUID> enteredEntities, UUID entityUuid) {
		if (!enteredEntities.contains(entityUuid)) {
			return enteredEntities;
		}
		List<UUID> updated = new ArrayList<>(enteredEntities);
		updated.remove(entityUuid);
		return updated;
	}

	private record ReturnTarget(ServerLevel level, String levelId, double x, double y, double z) {}

	private record RoomSectionPos(int x, int y, int z) {
		private BlockPos blockPosition() {
			return new BlockPos(x << 4, y << 4, z << 4);
		}

		private ListTag toNbt() {
			ListTag nbt = new ListTag();
			nbt.add(IntTag.valueOf(x));
			nbt.add(IntTag.valueOf(y));
			nbt.add(IntTag.valueOf(z));
			return nbt;
		}

		private static RoomSectionPos fromNbt(ListTag nbt) {
			if (nbt.size() == 3 && nbt.getElementType() == Tag.TAG_INT) {
				return new RoomSectionPos(nbt.getInt(0), nbt.getInt(1), nbt.getInt(2));
			}
			return null;
		}
	}

	public record RoomRecord(UUID turtleUuid, UUID roomId, boolean generated, String roomLevel,
			Integer roomSectionX, Integer roomSectionY, Integer roomSectionZ, UUID occupyingPlayer,
			List<UUID> enteredEntities, String returnLevel, Double returnX, Double returnY, Double returnZ,
			String turtleLevel, Double turtleX, Double turtleY, Double turtleZ) {
		private static final String TURTLE_UUID = "Turtle";
		private static final String ROOM_UUID = "Room";
		private static final String GENERATED = "Generated";
		private static final String ROOM_LEVEL = "RoomLevel";
		private static final String ROOM_POS = "Pos";
		private static final String OCCUPYING_PLAYER = "OccupyingPlayer";
		private static final String ENTERED_ENTITIES = "EnteredEntities";
		private static final String RETURN_LEVEL = "ReturnLevel";
		private static final String RETURN_X = "ReturnX";
		private static final String RETURN_Y = "ReturnY";
		private static final String RETURN_Z = "ReturnZ";
		private static final String TURTLE_LEVEL = "TurtleLevel";
		private static final String TURTLE_X = "TurtleX";
		private static final String TURTLE_Y = "TurtleY";
		private static final String TURTLE_Z = "TurtleZ";

		public RoomRecord {
			enteredEntities = enteredEntities != null ? List.copyOf(enteredEntities) : List.of();
		}

		private RoomRecord of(UUID owner) {
			return owner.equals(turtleUuid) ? this : new RoomRecord(owner, roomId, generated, roomLevel,
					roomSectionX, roomSectionY, roomSectionZ, occupyingPlayer, enteredEntities,
					returnLevel, returnX, returnY, returnZ, turtleLevel, turtleX, turtleY, turtleZ);
		}

		private RoomRecord naming(UUID former, UUID now) {
			if (!isNamedIn(this, former)) return this;
			return new RoomRecord(turtleUuid, roomId, generated, roomLevel, roomSectionX, roomSectionY, roomSectionZ,
					former.equals(occupyingPlayer) ? now : occupyingPlayer,
					enteredEntities.stream().map(id -> id.equals(former) ? now : id).distinct().toList(),
					returnLevel, returnX, returnY, returnZ, turtleLevel, turtleX, turtleY, turtleZ);
		}

		public CompoundTag toNbt() {
			CompoundTag nbt = new CompoundTag();
			nbt.putUUID(TURTLE_UUID, turtleUuid);
			nbt.putUUID(ROOM_UUID, roomId);
			nbt.putBoolean(GENERATED, generated);
			if (roomLevel != null) {
				nbt.putString(ROOM_LEVEL, roomLevel);
			}
			RoomSectionPos roomSection = roomSection(this);
			if (roomSection != null) {
				nbt.put(ROOM_POS, roomSection.toNbt());
			}
			if (occupyingPlayer != null) {
				nbt.putUUID(OCCUPYING_PLAYER, occupyingPlayer);
			}
			if (!enteredEntities.isEmpty()) {
				ListTag entityIds = new ListTag();
				for (UUID entityId : enteredEntities) {
					entityIds.add(NbtUtils.createUUID(entityId));
				}
				nbt.put(ENTERED_ENTITIES, entityIds);
			}
			if (returnLevel != null) {
				nbt.putString(RETURN_LEVEL, returnLevel);
			}
			if (returnX != null) {
				nbt.putDouble(RETURN_X, returnX);
			}
			if (returnY != null) {
				nbt.putDouble(RETURN_Y, returnY);
			}
			if (returnZ != null) {
				nbt.putDouble(RETURN_Z, returnZ);
			}
			if (turtleLevel != null) {
				nbt.putString(TURTLE_LEVEL, turtleLevel);
			}
			if (turtleX != null) {
				nbt.putDouble(TURTLE_X, turtleX);
			}
			if (turtleY != null) {
				nbt.putDouble(TURTLE_Y, turtleY);
			}
			if (turtleZ != null) {
				nbt.putDouble(TURTLE_Z, turtleZ);
			}
			return nbt;
		}

		public static RoomRecord fromNbt(CompoundTag nbt) {
			if (!nbt.hasUUID(TURTLE_UUID) || !nbt.hasUUID(ROOM_UUID)) {
				return null;
			}
			UUID turtleUuid = nbt.getUUID(TURTLE_UUID);
			UUID roomId = nbt.getUUID(ROOM_UUID);
			boolean generated = nbt.getBoolean(GENERATED);
			String roomLevel = nbt.contains(ROOM_LEVEL) ? nbt.getString(ROOM_LEVEL) : null;
			RoomSectionPos roomSection = RoomSectionPos.fromNbt(nbt.getList(ROOM_POS, Tag.TAG_INT));
			UUID occupyingPlayer = nbt.hasUUID(OCCUPYING_PLAYER) ? nbt.getUUID(OCCUPYING_PLAYER) : null;
			List<UUID> enteredEntities = new ArrayList<>();
			ListTag enteredEntityIds = nbt.getList(ENTERED_ENTITIES, Tag.TAG_INT_ARRAY);
			for (Tag element : enteredEntityIds) {
				UUID entityId = NbtUtils.loadUUID(element);
				if (entityId != null) {
					enteredEntities.add(entityId);
				}
			}
			String returnLevel = nbt.contains(RETURN_LEVEL) ? nbt.getString(RETURN_LEVEL) : null;
			Double returnX = nbt.contains(RETURN_X) ? nbt.getDouble(RETURN_X) : null;
			Double returnY = nbt.contains(RETURN_Y) ? nbt.getDouble(RETURN_Y) : null;
			Double returnZ = nbt.contains(RETURN_Z) ? nbt.getDouble(RETURN_Z) : null;
			String turtleLevel = nbt.contains(TURTLE_LEVEL) ? nbt.getString(TURTLE_LEVEL) : null;
			Double turtleX = nbt.contains(TURTLE_X) ? nbt.getDouble(TURTLE_X) : null;
			Double turtleY = nbt.contains(TURTLE_Y) ? nbt.getDouble(TURTLE_Y) : null;
			Double turtleZ = nbt.contains(TURTLE_Z) ? nbt.getDouble(TURTLE_Z) : null;
			return new RoomRecord(turtleUuid, roomId, generated, roomLevel,
					roomSection != null ? roomSection.x() : null,
					roomSection != null ? roomSection.y() : null,
					roomSection != null ? roomSection.z() : null,
					occupyingPlayer, enteredEntities,
					returnLevel, returnX, returnY, returnZ, turtleLevel, turtleX, turtleY, turtleZ);
		}
	}
}
