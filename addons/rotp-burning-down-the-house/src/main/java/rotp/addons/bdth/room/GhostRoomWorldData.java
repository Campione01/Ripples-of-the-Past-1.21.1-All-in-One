package rotp.addons.bdth.room;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.data.GhostCrackLocation;

/**
 * The ghost dimension's own record: room allocation, built/restock state, the offline guest list, the owner's fallback
 * exit and every entrant's return position (the active external cracks are in {@link GhostCrackRecords}).
 */
public final class GhostRoomWorldData extends SavedData {
    public static final String NAME = "burningdownthehouse_ghost_rooms";
    public static final int VERSION = 1;
    public static final int CELL_SIZE = 32;
    public static final int ROOM_Y = 64;
    private static final SavedData.Factory<GhostRoomWorldData> FACTORY =
            new SavedData.Factory<>(GhostRoomWorldData::new, GhostRoomWorldData::load, null);

    private final Map<UUID, Room> rooms = new LinkedHashMap<>();
    private final Map<UUID, CreatureVisit> creatureVisits = new LinkedHashMap<>();
    private int nextRoomIndex;

    @Nullable
    public static GhostRoomWorldData get(@Nullable ServerLevel ghostLevel) {
        return ghostLevel != null ? ghostLevel.getDataStorage().computeIfAbsent(FACTORY, NAME) : null;
    }

    @Nullable
    public static GhostRoomWorldData get(MinecraftServer server) {
        return get(server.getLevel(BdthAddon.GHOST_ROOM));
    }

    public Room getOrCreateRoom(UUID owner) {
        Room room = rooms.get(owner);
        if (room == null) {
            room = new Room(this, nextRoomIndex++);
            rooms.put(owner, room);
            setDirty();
        }
        return room;
    }

    @Nullable
    public Room getRoom(UUID owner) {
        return rooms.get(owner);
    }

    /** A player has another id from now on. A room they already had under that one is kept for the former id. */
    public void playerGoesOnAs(UUID former, UUID player) {
        Room room = rooms.remove(former);
        if (room != null) {
            Room other = rooms.put(player, room);
            if (other != null) {
                rooms.put(former, other);
            }
        }
        for (Room each : rooms.values()) {
            GhostCrackLocation entry = each.entries.remove(former);
            if (entry != null) {
                each.entries.put(player, entry);
            }
            if (each.guests.remove(former)) {
                each.guests.add(player);
            }
        }
        setDirty();
    }

    @Nullable
    public Room getRoomWithEntry(UUID player) {
        for (Room room : rooms.values()) {
            if (room.getEntry(player) != null) {
                return room;
            }
        }
        return null;
    }

    @Nullable
    public UUID getRoomAt(BlockPos pos) {
        for (Map.Entry<UUID, Room> entry : rooms.entrySet()) {
            if (entry.getValue().contains(pos)) {
                return entry.getKey();
            }
        }
        return null;
    }

    public Map<UUID, Room> rooms() {
        return Collections.unmodifiableMap(rooms);
    }

    @Nullable
    CreatureVisit creatureVisit(@Nullable UUID mob) {
        return creatureVisits.get(mob);
    }

    void recordCreatureVisit(CreatureVisit visit) {
        creatureVisits.put(visit.mob(), visit);
        setDirty();
    }

    void removeCreatureVisit(UUID mob) {
        if (creatureVisits.remove(mob) != null) {
            setDirty();
        }
    }

    List<CreatureVisit> dueCreatureVisits(long now) {
        return creatureVisits.isEmpty() ? List.of()
                : creatureVisits.values().stream().filter(visit -> visit.returnAt() <= now).toList();
    }

    List<CreatureVisit> activeCreatureVisits() {
        return List.copyOf(creatureVisits.values());
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider provider) {
        nbt.putInt("Version", VERSION);
        ListTag list = new ListTag();
        rooms.forEach((owner, room) -> {
            CompoundTag roomNbt = room.toNbt();
            roomNbt.putUUID("Owner", owner);
            list.add(roomNbt);
        });
        nbt.put("Rooms", list);
        nbt.putInt("NextIndex", nextRoomIndex);
        ListTag visits = new ListTag();
        creatureVisits.values().forEach(visit -> visits.add(visit.toNbt()));
        nbt.put("CreatureVisits", visits);
        return nbt;
    }

    private static GhostRoomWorldData load(CompoundTag nbt, HolderLookup.Provider provider) {
        GhostRoomWorldData data = new GhostRoomWorldData();
        data.nextRoomIndex = Math.max(0, nbt.getInt("NextIndex"));
        Set<Integer> usedIndices = new java.util.HashSet<>();
        for (Tag tag : nbt.getList("Rooms", Tag.TAG_COMPOUND)) {
            CompoundTag roomNbt = (CompoundTag) tag;
            if (!roomNbt.hasUUID("Owner")) continue;
            Room room = Room.fromNbt(data, roomNbt);
            // two owners must never share a cell
            if (room.index < 0 || !usedIndices.add(room.index)) continue;
            data.rooms.put(roomNbt.getUUID("Owner"), room);
            data.nextRoomIndex = Math.max(data.nextRoomIndex, room.index + 1);
        }
        for (Tag tag : nbt.getList("CreatureVisits", Tag.TAG_COMPOUND)) {
            CreatureVisit visit = CreatureVisit.fromNbt((CompoundTag) tag);
            if (visit != null) {
                data.creatureVisits.put(visit.mob(), visit);
            }
        }
        return data;
    }

    record CreatureVisit(UUID mob, UUID entrance, ResourceKey<Level> source, Vec3 position, float yaw,
                         long returnAt, ChunkPos ghostChunk, boolean noAi, boolean invulnerable, boolean invisible,
                         boolean visitEffect) {
        private CompoundTag toNbt() {
            CompoundTag nbt = new CompoundTag();
            nbt.putUUID("Mob", mob);
            nbt.putUUID("Entrance", entrance);
            nbt.putString("Source", source.location().toString());
            nbt.putDouble("X", position.x);
            nbt.putDouble("Y", position.y);
            nbt.putDouble("Z", position.z);
            nbt.putFloat("Yaw", yaw);
            nbt.putLong("ReturnAt", returnAt);
            nbt.putLong("GhostChunk", ghostChunk.toLong());
            nbt.putBoolean("NoAi", noAi);
            nbt.putBoolean("Invulnerable", invulnerable);
            nbt.putBoolean("Invisible", invisible);
            nbt.putBoolean("VisitEffect", visitEffect);
            return nbt;
        }

        @Nullable
        private static CreatureVisit fromNbt(CompoundTag nbt) {
            ResourceLocation source = ResourceLocation.tryParse(nbt.getString("Source"));
            if (source == null || !nbt.hasUUID("Mob") || !nbt.hasUUID("Entrance")) {
                return null;
            }
            return new CreatureVisit(nbt.getUUID("Mob"), nbt.getUUID("Entrance"),
                    ResourceKey.create(Registries.DIMENSION, source),
                    new Vec3(nbt.getDouble("X"), nbt.getDouble("Y"), nbt.getDouble("Z")),
                    nbt.getFloat("Yaw"), nbt.getLong("ReturnAt"), new ChunkPos(nbt.getLong("GhostChunk")),
                    nbt.getBoolean("NoAi"), nbt.getBoolean("Invulnerable"), nbt.getBoolean("Invisible"),
                    nbt.getBoolean("VisitEffect"));
        }
    }

    public static final class Room {
        private final GhostRoomWorldData data;
        private final int index;
        private boolean built;
        private long lastRestock;
        @Nullable private GhostCrackLocation exit;
        private final Map<UUID, GhostCrackLocation> entries = new LinkedHashMap<>();
        private final Set<UUID> guests = new LinkedHashSet<>();

        private Room(GhostRoomWorldData data, int index) {
            this.data = data;
            this.index = index;
        }

        public int getIndex() {
            return index;
        }

        public BlockPos getOrigin() {
            int[] cell = spiralCell(index);
            return new BlockPos(cell[0] * CELL_SIZE, ROOM_Y, cell[1] * CELL_SIZE);
        }

        public boolean contains(BlockPos pos) {
            BlockPos o = getOrigin();
            return pos.getX() >= o.getX() && pos.getX() < o.getX() + GhostRoomBuilder.SIZE_XZ
                    && pos.getZ() >= o.getZ() && pos.getZ() < o.getZ() + GhostRoomBuilder.SIZE_XZ
                    && pos.getY() >= o.getY() && pos.getY() < o.getY() + GhostRoomBuilder.SIZE_Y;
        }

        public boolean isBuilt() {
            return built;
        }

        public void setBuilt() {
            built = true;
            data.setDirty();
        }

        public long getLastRestock() {
            return lastRestock;
        }

        public void setLastRestock(long gameTime) {
            lastRestock = gameTime;
            data.setDirty();
        }

        @Nullable
        public GhostCrackLocation getExit() {
            return exit;
        }

        public void setExit(GhostCrackLocation exit) {
            this.exit = exit;
            data.setDirty();
        }

        @Nullable
        public GhostCrackLocation getEntry(UUID player) {
            return entries.get(player);
        }

        public void setEntry(UUID player, GhostCrackLocation location) {
            entries.put(player, location);
            data.setDirty();
        }

        public boolean isGuest(UUID player) {
            return guests.contains(player);
        }

        public Set<UUID> getGuests() {
            return Collections.unmodifiableSet(guests);
        }

        public void setGuests(Collection<UUID> invited) {
            if (guests.size() == invited.size() && guests.containsAll(invited)) {
                return;
            }
            guests.clear();
            guests.addAll(invited);
            data.setDirty();
        }

        private CompoundTag toNbt() {
            CompoundTag nbt = new CompoundTag();
            nbt.putInt("Index", index);
            nbt.putBoolean("Built", built);
            nbt.putLong("LastRestock", lastRestock);
            if (exit != null) {
                nbt.put("Exit", exit.toNbt());
            }
            ListTag entryList = new ListTag();
            entries.forEach((player, location) -> {
                CompoundTag entryNbt = new CompoundTag();
                entryNbt.putUUID("Player", player);
                entryNbt.put("Exit", location.toNbt());
                entryList.add(entryNbt);
            });
            nbt.put("Entries", entryList);
            ListTag guestList = new ListTag();
            for (UUID guest : guests) {
                guestList.add(NbtUtils.createUUID(guest));
            }
            nbt.put("Guests", guestList);
            return nbt;
        }

        private static Room fromNbt(GhostRoomWorldData data, CompoundTag nbt) {
            Room room = new Room(data, nbt.getInt("Index"));
            room.built = nbt.getBoolean("Built");
            room.lastRestock = nbt.getLong("LastRestock");
            if (nbt.contains("Exit", Tag.TAG_COMPOUND)) {
                room.exit = GhostCrackLocation.fromNbt(nbt.getCompound("Exit"));
            }
            for (Tag tag : nbt.getList("Entries", Tag.TAG_COMPOUND)) {
                CompoundTag entryNbt = (CompoundTag) tag;
                if (!entryNbt.hasUUID("Player") || !entryNbt.contains("Exit", Tag.TAG_COMPOUND)) continue;
                GhostCrackLocation location = GhostCrackLocation.fromNbt(entryNbt.getCompound("Exit"));
                if (location != null) {
                    room.entries.put(entryNbt.getUUID("Player"), location);
                }
            }
            for (Tag tag : nbt.getList("Guests", Tag.TAG_INT_ARRAY)) {
                if (tag instanceof IntArrayTag array && array.size() == 4) {
                    room.guests.add(NbtUtils.loadUUID(tag));
                }
            }
            return room;
        }

        static int[] spiralCell(int n) {
            int x = 0;
            int z = 0;
            int dx = 1;
            int dz = 0;
            int segmentLength = 1;
            int segmentPassed = 0;
            int turns = 0;
            for (int i = 0; i < n; ++i) {
                x += dx;
                z += dz;
                if (++segmentPassed != segmentLength) continue;
                segmentPassed = 0;
                int tmp = dx;
                dx = -dz;
                dz = tmp;
                if (++turns % 2 != 0) continue;
                ++segmentLength;
            }
            return new int[] {x, z};
        }
    }
}
