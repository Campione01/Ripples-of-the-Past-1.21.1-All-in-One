package rotp.core.subsystems.uniqueness;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The Stands each player holds, kept for offline players too: the one equipped, the one a temporary loan reserves, and
 * the reservations add-ons and the core make for a Stand a player was made to give up for a time (Boy II Man's
 * custody, an erasure that can be undone). Changed on the server thread only; checks read an immutable snapshot.
 */
public final class PlayerStandRegistry extends SavedData {
	public static final String FILE_NAME = JojoMod.MOD_ID + "-stand_registry";

	public record Reservation(String key, ResourceLocation standId) {}

	public record Holding(String name, long lastSeen, @Nullable ResourceLocation equipped,
			@Nullable ResourceLocation loanReserved, List<Reservation> reservations) {
		public Holding {
			reservations = List.copyOf(reservations);
		}

		public boolean isEmpty() {
			return equipped == null && loanReserved == null && reservations.isEmpty();
		}

		/** The equipped Stand, then the reserved ones. */
		public Stream<ResourceLocation> heldIds() {
			return Stream.concat(Stream.concat(Stream.ofNullable(equipped), Stream.ofNullable(loanReserved)),
					reservations.stream().map(Reservation::standId));
		}
	}

	public record Snapshot(Map<UUID, Holding> holdings, Set<UUID> online) {
		static final Snapshot EMPTY = new Snapshot(Map.of(), Set.of());
	}

	private final Map<UUID, Holding> holdings = new LinkedHashMap<>();
	private final java.util.HashSet<UUID> online = new java.util.HashSet<>();
	private volatile Snapshot snapshot = Snapshot.EMPTY;
	private boolean onlineKnown;

	public static PlayerStandRegistry get(MinecraftServer server) {
		PlayerStandRegistry registry = server.overworld().getDataStorage().computeIfAbsent(
				new SavedData.Factory<>(() -> seeded(server), PlayerStandRegistry::load), FILE_NAME);
		if (!registry.onlineKnown && server.isSameThread()) {
			// loaded at the first check, which may come after players joined
			registry.onlineKnown = true;
			if (!server.isDedicatedServer()) {
				registry.forgetThoseNeverSeen();
			}
			server.getPlayerList().getPlayers().forEach(player -> registry.online.add(player.getUUID()));
			registry.publish();
		}
		return registry;
	}

	/**
	 * In a single player world a file can be of an earlier name of the host, who would never come back for its Stand: nobody
	 * holds one there before they have joined, which gives their entry its name. So also in a world that was seeded before.
	 */
	private void forgetThoseNeverSeen() {
		if (holdings.values().removeIf(holding -> holding.name().isEmpty())) {
			setDirty();
		}
	}

	/**
	 * A world that had no registry yet: every player the taken-Stand record names keeps his Stand (grandfathered), as long
	 * as the world has his player file, so a fake player's record does not lock a Stand away.
	 */
	private static PlayerStandRegistry seeded(MinecraftServer server) {
		PlayerStandRegistry registry = new PlayerStandRegistry();
		if (!server.isDedicatedServer()) {
			registry.setDirty();
			return registry;
		}
		var playerData = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		int seeded = registry.seedFrom(StandHolders.get(server).heldStands(),
				uuid -> Files.isRegularFile(playerData.resolve(uuid + ".dat")), System.currentTimeMillis());
		registry.setDirty();
		if (seeded > 0) {
			JojoMod.getLogger().info("Stand uniqueness: kept the Stands of {} players already in the world", seeded);
		}
		return registry;
	}

	@ApiStatus.Internal
	public int seedFrom(Map<UUID, ResourceLocation> held, Predicate<UUID> isRealPlayer, long now) {
		int count = 0;
		for (var entry : held.entrySet()) {
			if (entry.getValue() != null && !holdings.containsKey(entry.getKey()) && isRealPlayer.test(entry.getKey())) {
				holdings.put(entry.getKey(), new Holding("", now, entry.getValue(), null, List.of()));
				count++;
			}
		}
		publish();
		setDirty();
		return count;
	}

	public Snapshot snapshot() {
		return snapshot;
	}

	@Nullable
	public Holding holding(UUID player) {
		return snapshot.holdings().get(player);
	}

	/**
	 * The player's Stands as his power has them now. A new equipped Stand of another family ends the reservations of Stands
	 * he gave up: he has moved on from them.
	 */
	/** The player's entry as his saved data has it, for one who is offline: his last-seen time stays. */
	void rederive(UUID player, long fileTime, @Nullable ResourceLocation equipped, @Nullable ResourceLocation loanReserved,
			Function<ResourceLocation, ResourceLocation> identity) {
		Holding old = holdings.get(player);
		update(player, old != null ? old.name() : "", old != null ? old.lastSeen() : fileTime, equipped, loanReserved, identity);
	}

	void update(UUID player, String name, long now, @Nullable ResourceLocation equipped, @Nullable ResourceLocation loanReserved,
			Function<ResourceLocation, ResourceLocation> identity) {
		Holding old = holdings.get(player);
		List<Reservation> reservations = old != null ? old.reservations() : List.of();
		if (equipped != null && (old == null || !equipped.equals(old.equipped()))) {
			ResourceLocation family = identity.apply(equipped);
			reservations = reservations.stream().filter(reservation -> identity.apply(reservation.standId()).equals(family)).toList();
		}
		put(player, new Holding(name, now, equipped, loanReserved, reservations));
	}

	void reserve(UUID player, String name, long now, Reservation reservation) {
		Holding old = holdings.get(player);
		List<Reservation> reservations = new ArrayList<>(old != null ? old.reservations() : List.of());
		reservations.removeIf(existing -> existing.key().equals(reservation.key()));
		reservations.add(reservation);
		put(player, old != null
				? new Holding(old.name().isEmpty() ? name : old.name(), Math.max(old.lastSeen(), now), old.equipped(), old.loanReserved(), reservations)
				: new Holding(name, now, null, null, reservations));
	}

	boolean releaseReservation(UUID player, String key) {
		Holding old = holdings.get(player);
		if (old == null || old.reservations().stream().noneMatch(reservation -> reservation.key().equals(key))) {
			return false;
		}
		put(player, new Holding(old.name(), old.lastSeen(), old.equipped(), old.loanReserved(),
				old.reservations().stream().filter(reservation -> !reservation.key().equals(key)).toList()));
		return true;
	}

	/** Somebody goes on under another id: whatever was held for them is theirs under it, and nothing stays under the old one. */
	void goesOnAs(UUID former, UUID player, String name, long now) {
		Holding left = holdings.remove(former);
		if (left == null) {
			return;
		}
		Holding own = holdings.get(player);
		Map<String, Reservation> reservations = new LinkedHashMap<>();
		Stream.concat(own != null ? own.reservations().stream() : Stream.empty(), left.reservations().stream())
				.forEach(reservation -> reservations.put(reservation.key(), reservation));
		holdings.put(player, new Holding(name, now, left.equipped(), left.loanReserved(), List.copyOf(reservations.values())));
		publish();
		setDirty();
	}

	/** Makes the player's entry the one they had at another time; null for none. */
	void replace(UUID player, @Nullable Holding holding) {
		put(player, holding != null ? holding : new Holding("", 0L, null, null, List.of()));
	}

	/** Drops the whole entry: an operator's release of an offline player's Stands. */
	@Nullable
	Holding remove(UUID player) {
		Holding removed = holdings.remove(player);
		if (removed != null) {
			publish();
			setDirty();
		}
		return removed;
	}

	void setOnline(UUID player, boolean isOnline, long now) {
		boolean changed = isOnline ? online.add(player) : online.remove(player);
		Holding old = holdings.get(player);
		if (old != null) {
			holdings.put(player, new Holding(old.name(), now, old.equipped(), old.loanReserved(), old.reservations()));
			setDirty();
			changed = true;
		}
		if (changed) {
			publish();
		}
	}

	@ApiStatus.Internal
	public void setLastSeenForTests(UUID player, long lastSeen) {
		Holding old = holdings.get(player);
		if (old != null) {
			put(player, new Holding(old.name(), lastSeen, old.equipped(), old.loanReserved(), old.reservations()));
		}
	}

	private void put(UUID player, Holding holding) {
		boolean changed;
		if (holding.isEmpty()) {
			changed = holdings.remove(player) != null;
		}
		else {
			changed = !Objects.equals(holdings.put(player, holding), holding);
		}
		if (changed) {
			publish();
			setDirty();
		}
	}

	private void publish() {
		snapshot = new Snapshot(Collections.unmodifiableMap(new LinkedHashMap<>(holdings)), Set.copyOf(online));
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag players = new CompoundTag();
		holdings.forEach((player, holding) -> {
			CompoundTag entry = new CompoundTag();
			entry.putString("Name", holding.name());
			entry.putLong("LastSeen", holding.lastSeen());
			if (holding.equipped() != null) {
				entry.putString("Equipped", holding.equipped().toString());
			}
			if (holding.loanReserved() != null) {
				entry.putString("LoanReserved", holding.loanReserved().toString());
			}
			ListTag reservations = new ListTag();
			for (Reservation reservation : holding.reservations()) {
				CompoundTag reserved = new CompoundTag();
				reserved.putString("Key", reservation.key());
				reserved.putString("Stand", reservation.standId().toString());
				reservations.add(reserved);
			}
			entry.put("Reservations", reservations);
			players.put(player.toString(), entry);
		});
		tag.put("Players", players);
		return tag;
	}

	public static PlayerStandRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
		PlayerStandRegistry registry = new PlayerStandRegistry();
		registry.readFrom(tag);
		registry.setDirty(false);
		return registry;
	}

	/** Replaces every entry with the saved ones; game tests put the world's registry back with it. */
	@ApiStatus.Internal
	public void readFrom(CompoundTag tag) {
		holdings.clear();
		CompoundTag players = tag.getCompound("Players");
		for (String key : players.getAllKeys()) {
			UUID player;
			try {
				player = UUID.fromString(key);
			}
			catch (IllegalArgumentException e) {
				continue;
			}
			CompoundTag entry = players.getCompound(key);
			List<Reservation> reservations = new ArrayList<>();
			for (Tag element : entry.getList("Reservations", Tag.TAG_COMPOUND)) {
				CompoundTag reserved = (CompoundTag) element;
				ResourceLocation standId = ResourceLocation.tryParse(reserved.getString("Stand"));
				if (standId != null) {
					reservations.add(new Reservation(reserved.getString("Key"), standId));
				}
			}
			Holding holding = new Holding(entry.getString("Name"), entry.getLong("LastSeen"),
					id(entry, "Equipped"), id(entry, "LoanReserved"), reservations);
			if (!holding.isEmpty()) {
				holdings.put(player, holding);
			}
		}
		publish();
		setDirty();
	}

	@Nullable
	private static ResourceLocation id(CompoundTag entry, String key) {
		return entry.contains(key, Tag.TAG_STRING) ? ResourceLocation.tryParse(entry.getString(key)) : null;
	}
}
