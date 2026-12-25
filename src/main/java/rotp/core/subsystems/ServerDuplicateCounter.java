package rotp.core.subsystems;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.apache.commons.lang3.mutable.MutableInt;

import rotp.core.core.JojoMod;
import rotp.core.util.functions.NBTUtil;
import rotp.core.util.objects_java.ReuseableStream;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

public class ServerDuplicateCounter {
	public UniquenessPriority _mode;
	public Map<ResourceLocation, MutableInt> _serverWideCounter = new HashMap<>();
	public Map<UUID, Map<ResourceLocation, MutableInt>> _perPlayerCounters = new HashMap<>();

	public ServerDuplicateCounter(UniquenessPriority mode) {
		this._mode = mode;
	}
	
	public static record EntryCounter<T>(T value, ResourceLocation id, int seenByPlayer, int seenOnServer) {}

	public <T> Stream<T> getMostUnique(UUID playerId, Stream<T> eligible, Function<T, ResourceLocation> getId) {
		return getMostUnique(_mode, playerId, eligible, getId);
	}

	public <T> Stream<T> getMostUnique(UniquenessPriority mode, UUID playerId, Stream<T> eligible, Function<T, ResourceLocation> getId) {
		Map<ResourceLocation, MutableInt> playerCounter = _perPlayerCounters.get(playerId);
		Stream<EntryCounter<T>> counters = eligible.map(entry -> {
			ResourceLocation id = getId.apply(entry);
			return new EntryCounter<>(entry, id, 
					playerCounter != null ? getValue(playerCounter.get(id)) : 0, 
					getValue(_serverWideCounter.get(id)));
		});
		
		Stream<EntryCounter<T>> mostUnique;
		switch (mode) {
			case FOR_PLAYER -> {
				mostUnique = getAllMin(getAllMin(counters, 
						EntryCounter::seenByPlayer), 
						EntryCounter::seenOnServer);
			}
			case ON_SERVER -> {
				mostUnique = getAllMin(getAllMin(counters, 
						EntryCounter::seenOnServer), 
						EntryCounter::seenByPlayer);
			}
			case FOR_PLAYER_UNIQUE -> {
				mostUnique = getAllMin(getAllMin(counters, 
						EntryCounter::seenByPlayer, 0), 
						EntryCounter::seenOnServer);
			}
			case ON_SERVER_UNIQUE -> {
				mostUnique = getAllMin(getAllMin(counters, 
						EntryCounter::seenOnServer, 0), 
						EntryCounter::seenByPlayer);
			}
			default -> throw new UnsupportedOperationException("Unimplemented case: " + mode);
		}
		return mostUnique.map(EntryCounter::value);
	}

	public void incrementCounter(UUID playerId, ResourceLocation valueId) {
		_perPlayerCounters.computeIfAbsent(
				playerId, __ -> new HashMap<>()).computeIfAbsent(
						valueId, __ -> new MutableInt(0)).increment();
		_serverWideCounter.computeIfAbsent(valueId, __ -> new MutableInt(0)).increment();
	}
	
	public void decrementCounter(UUID playerId, ResourceLocation valueId) {
		Map<ResourceLocation, MutableInt> perPlayer = this._perPlayerCounters.get(playerId);
		if (perPlayer != null) {
			MutableInt count = perPlayer.get(valueId);
			if (count != null) count.decrement();
		}
		MutableInt count = _serverWideCounter.get(valueId);
		if (count != null) count.decrement();
	}
	
	/*
	 * Possible use case - Stand rerolls
	 * (which won't be a thing in 1.21.1 base ROTP, but idk, maybe someone will want to make an old-style server with them)
	 */
	public void decrementOnlyOnServer(ResourceLocation valueId) {
		MutableInt count = _serverWideCounter.get(valueId);
		if (count != null) count.decrement();
	}

	public void incrementOnlyOnServer(ResourceLocation valueId) {
		_serverWideCounter.computeIfAbsent(valueId, __ -> new MutableInt(0)).increment();
	}

	
	public int getSeenOnServer(ResourceLocation entryId) {
		return getValue(_serverWideCounter.get(entryId));
	}
	
	public int getSeenByPlayer(UUID playerId, ResourceLocation entryId) {
		Map<ResourceLocation, MutableInt> playerCounters = _perPlayerCounters.get(playerId);
		return playerCounters != null ? getValue(playerCounters.get(entryId)) : 0;
	}
	
	
	public static int getValue(@Nullable MutableInt counter) {
		return counter != null ? counter.intValue() : 0;
	}
	
	public static <T> Stream<T> getAllMin(Stream<T> stream, ToIntFunction<? super T> mapper) {
		ReuseableStream<T> _stream = new ReuseableStream<>(stream);
		int minValue = _stream.getStream().mapToInt(mapper).min().orElse(0);
		return _stream.getStream().filter(entry -> mapper.applyAsInt(entry) == minValue);
	}
	
	public static <T> Stream<T> getAllMin(Stream<T> stream, ToIntFunction<? super T> mapper, int upperLimit) {
		ReuseableStream<T> _stream = new ReuseableStream<>(stream);
		int minValue = _stream.getStream().mapToInt(mapper).min().orElse(0);
		if (minValue > upperLimit) return Stream.empty();
		return _stream.getStream().filter(entry -> mapper.applyAsInt(entry) == minValue);
	}


	public CompoundTag serializeNBT() {
		CompoundTag nbt = new CompoundTag();
		
		CompoundTag onServer = new CompoundTag();
		for (var serverCounterEntry : _serverWideCounter.entrySet()) {
			onServer.putInt(serverCounterEntry.getKey().toString(), serverCounterEntry.getValue().intValue());
		}
		nbt.put("server", onServer);
		
		CompoundTag perPlayer = new CompoundTag();
		for (var perPlayerMap : _perPlayerCounters.entrySet()) {
			CompoundTag forPlayer = new CompoundTag();
			for (var playerCounterEntry : perPlayerMap.getValue().entrySet()) {
				forPlayer.putInt(playerCounterEntry.getKey().toString(), playerCounterEntry.getValue().intValue());
			}
			perPlayer.put(perPlayerMap.getKey().toString(), forPlayer);
		}
		nbt.put("players", perPlayer);
		
		return nbt;
	}

	public void deserializeNBT(CompoundTag nbt) {
		_serverWideCounter.clear();
		NBTUtil.getCompoundOptional(nbt, "server").ifPresent(onServer -> {
			for (String entry : onServer.getAllKeys()) {
				_serverWideCounter.put(ResourceLocation.parse(entry), new MutableInt(onServer.getInt(entry)));
			}
		});
		
		_perPlayerCounters.clear();
		NBTUtil.getCompoundOptional(nbt, "players").ifPresent(perPlayer -> {
			for (String playerId : perPlayer.getAllKeys()) {
				var perPlayerMap = _perPlayerCounters.computeIfAbsent(UUID.fromString(playerId), __ -> new HashMap<>());
				CompoundTag forPlayer = perPlayer.getCompound(playerId);
				for (String entry : forPlayer.getAllKeys()) {
					perPlayerMap.put(ResourceLocation.parse(entry), new MutableInt(forPlayer.getInt(entry)));
				}
			}
		});
	}


	/*
	 * 1.16 SaveFileUtilCap.timesStandsTaken: which Stand each player on the server holds.
	 * Read by the standArrowMode pool filter (LEAST_TAKEN / NOT_TAKEN).
	 */
	public static class StandHolders extends SavedData {
		public static final String FILE_NAME = JojoMod.MOD_ID + "-stands_taken";
		private final Map<UUID, ResourceLocation> holders = new HashMap<>();
		private final LinkedHashMap<UUID, ResourceLocation> discs = new LinkedHashMap<>();
		// Both count indexes are rebuilt from the individual records on load.
		private final Map<ResourceLocation, MutableInt> onDisc = new HashMap<>();
		public final ServerDuplicateCounter counter = new ServerDuplicateCounter(UniquenessPriority.ON_SERVER);

		public static StandHolders get(MinecraftServer server) {
			return server.overworld().getDataStorage().computeIfAbsent(
					new SavedData.Factory<>(StandHolders::new, StandHolders::load), FILE_NAME);
		}

		// idempotent: setting the same Stand again does not count it twice
		public void setHeld(UUID playerId, @Nullable ResourceLocation standId) {
			ResourceLocation old = standId != null ? holders.put(playerId, standId) : holders.remove(playerId);
			if (Objects.equals(old, standId)) return;
			if (old != null) counter.decrementCounter(playerId, old);
			if (standId != null) counter.incrementCounter(playerId, standId);
			setDirty();
		}

		@Nullable
		public ResourceLocation getHeld(UUID playerId) {
			return holders.get(playerId);
		}

		public Map<UUID, ResourceLocation> heldStands() {
			return Map.copyOf(holders);
		}

		// Reservations no disc item carries (r774's per-Stand counts, count-only callers) get name-based (version 3)
		// UUIDs. A marked disc carries a random (version 4) one.
		public void putOnDisc(ResourceLocation standId) {
			putOnDisc(unidentifiedId(standId, UUID.randomUUID().toString()), standId);
		}

		public void putOnDisc(UUID discId, ResourceLocation standId) {
			if (discs.putIfAbsent(discId, standId) != null) return;
			onDisc.computeIfAbsent(standId, __ -> new MutableInt(0)).increment();
			counter.incrementOnlyOnServer(standId);
			setDirty();
		}

		private static UUID unidentifiedId(ResourceLocation standId, String salt) {
			return UUID.nameUUIDFromBytes((standId + "#" + salt).getBytes(StandardCharsets.UTF_8));
		}

		// Count-only callers undo an unidentified entry first, so a marked disc keeps its record. Item transfers always
		// supply the exact UUID.
		public boolean takeFromDisc(ResourceLocation standId) {
			UUID discId = latestOnDisc(standId, true);
			if (discId == null) discId = latestOnDisc(standId, false);
			return discId != null && takeFromDisc(discId, standId);
		}

		/** For a disc marked before discs had identities: never spends a marked disc's record. */
		public boolean takeUnidentifiedFromDisc(ResourceLocation standId) {
			UUID discId = latestOnDisc(standId, true);
			return discId != null && takeFromDisc(discId, standId);
		}

		@Nullable
		private UUID latestOnDisc(ResourceLocation standId, boolean unidentifiedOnly) {
			return discs.reversed().entrySet().stream()
					.filter(entry -> entry.getValue().equals(standId) && (!unidentifiedOnly || entry.getKey().version() == 3))
					.map(Map.Entry::getKey).findFirst().orElse(null);
		}

		public boolean takeFromDisc(UUID discId, ResourceLocation standId) {
			if (!discs.remove(discId, standId)) return false;
			MutableInt count = onDisc.get(standId);
			count.decrement();
			if (count.intValue() <= 0) onDisc.remove(standId);
			counter.decrementOnlyOnServer(standId);
			setDirty();
			return true;
		}

		public int getOnDisc(ResourceLocation standId) {
			return getValue(onDisc.get(standId));
		}

		/**
		 * Every Stand that at least one disc keeps for the one it was taken out of.
		 *
		 * @param except discs, by id, that do not count
		 */
		public Set<ResourceLocation> standsOnDiscs(Set<UUID> except) {
			return discs.entrySet().stream().filter(entry -> !except.contains(entry.getKey())).map(Map.Entry::getValue)
					.collect(Collectors.toSet());
		}

		/** Whether a disc with this id still keeps its Stand. */
		public boolean isOnRecord(UUID discId) {
			return discs.containsKey(discId);
		}

		/** The Stand that each disc on record keeps, by the disc's id. */
		public Map<UUID, ResourceLocation> standsByDisc() {
			return Map.copyOf(discs);
		}

		public List<String> discRecords() {
			return discs.entrySet().stream().map(entry -> entry.getValue() + "#" + entry.getKey()).sorted().toList();
		}

		public boolean removeDiscRecord(String record) {
			if (record == null) return false;
			int separator = record.indexOf('#');
			if (separator <= 0 || record.length() - separator != 37) return false;
			UUID discId;
			try {
				discId = UUID.fromString(record.substring(separator + 1));
			}
			catch (IllegalArgumentException e) {
				return false;
			}
			ResourceLocation standId = discs.get(discId);
			return standId != null && record.equals(standId + "#" + discId) && takeFromDisc(discId, standId);
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			CompoundTag held = new CompoundTag();
			holders.forEach((playerId, standId) -> held.putString(playerId.toString(), standId.toString()));
			tag.put("Holders", held);
			CompoundTag onDiscTag = new CompoundTag();
			discs.forEach((discId, standId) -> onDiscTag.putString(discId.toString(), standId.toString()));
			tag.put("OnDisc", onDiscTag);
			return tag;
		}

		public static StandHolders load(CompoundTag tag, HolderLookup.Provider registries) {
			StandHolders data = new StandHolders();
			readRecords(tag.getCompound("Holders"), data::setHeld);
			CompoundTag onDiscTag = tag.getCompound("OnDisc");
			readRecords(onDiscTag, data::putOnDisc);
			// r774 kept a count per Stand: each becomes that many unidentified records, the same ones on every load
			boolean converted = false;
			for (String key : onDiscTag.getAllKeys()) {
				ResourceLocation standId = ResourceLocation.tryParse(key);
				if (standId == null || !(onDiscTag.get(key) instanceof NumericTag count)) continue;
				for (int i = 0; i < count.getAsInt(); i++) {
					data.putOnDisc(unidentifiedId(standId, "r774 " + i), standId);
					converted = true;
				}
			}
			data.setDirty(converted);
			return data;
		}

		private static void readRecords(CompoundTag records, BiConsumer<UUID, ResourceLocation> add) {
			for (String key : records.getAllKeys()) {
				if (records.getTagType(key) != Tag.TAG_STRING) continue;
				ResourceLocation standId = ResourceLocation.tryParse(records.getString(key));
				UUID id;
				try {
					id = UUID.fromString(key);
				}
				catch (IllegalArgumentException e) {
					continue;
				}
				if (standId != null) {
					add.accept(id, standId);
				}
			}
		}
	}


	public enum UniquenessPriority {
		/* filter for the entries most unique FOR THE PLAYER,
		 * then pick the ones most unique ON THE SERVER 
		 * (for PvE-focused content)
		 */
		FOR_PLAYER,
		/* filter for the entries most unique ON THE SERVER, 
		 * then pick the ones most unique FOR THE PLAYER 
		 * (for PvP-focused content)
		 */
		ON_SERVER,
		
		/* an extra condition that the player won't get an entry they've already seen
		 * (for example, special encounters)
		 */
		FOR_PLAYER_UNIQUE,
		/* same for servers (NOT_TAKEN standRandomPoolFilter config setting)
		 */
		ON_SERVER_UNIQUE
	}

	
	
	
	
	public static void test() {
		ServerDuplicateCounter test = new ServerDuplicateCounter(ServerDuplicateCounter.UniquenessPriority.FOR_PLAYER);
		int entriesCount = 5;
		int playersCount = 3;
		
		List<ResourceLocation> entries = new ArrayList<>();
		UUID[] players = new UUID[playersCount];
		
		for (int i = 0; i < entriesCount; i++) {
			entries.add(ResourceLocation.fromNamespaceAndPath("entry", String.valueOf(i)));
		}
		
		for (int i = 0; i < players.length; i++) {
			boolean duplicatePlayer;
			do {
				players[i] = UUID.randomUUID();
				duplicatePlayer = false;
				for (int j = 0; j < i && !duplicatePlayer; j++) {
					if (players[i].equals(players[j])) {
						duplicatePlayer = true;
					}
				}
			} while (duplicatePlayer);
		}
		
		for (int i = 0; i < 3; i++) test.incrementCounter(players[0], entries.get(0));
		for (int i = 0; i < 3; i++) test.incrementCounter(players[0], entries.get(1));
		for (int i = 0; i < 6; i++) test.incrementCounter(players[0], entries.get(2));
		for (int i = 0; i < 1; i++) test.incrementCounter(players[0], entries.get(3));
		for (int i = 0; i < 1; i++) test.incrementCounter(players[0], entries.get(4));
		
		for (int i = 0; i < 10; i++) test.incrementCounter(players[1], entries.get(3));
		for (int i = 0; i < 10; i++) test.incrementCounter(players[1], entries.get(4));
		
		for (int i = 0; i < 20; i++) test.incrementCounter(players[2], entries.get(0));
		for (int i = 0; i < 4; i++) test.incrementCounter(players[2], entries.get(1));
		for (int i = 0; i < 1; i++) test.incrementCounter(players[2], entries.get(2));

		// Note: Add -ea to VM args to enable assert
		test._mode = ServerDuplicateCounter.UniquenessPriority.FOR_PLAYER;
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[0], entries.stream(), Function.identity()), 
				entries.get(3), entries.get(4));
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[1], entries.stream(), Function.identity()), 
				entries.get(1), entries.get(2));
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[2], entries.stream(), Function.identity()), 
				entries.get(3), entries.get(4));
		
		test._mode = ServerDuplicateCounter.UniquenessPriority.ON_SERVER;
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[0], entries.stream(), Function.identity()), 
				entries.get(1));
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[1], entries.stream(), Function.identity()), 
				entries.get(1), entries.get(2));
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[2], entries.stream(), Function.identity()), 
				entries.get(2));
		
		test._mode = ServerDuplicateCounter.UniquenessPriority.FOR_PLAYER_UNIQUE;
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[0], entries.stream(), Function.identity())
				);
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[1], entries.stream(), Function.identity()), 
				entries.get(1), entries.get(2));
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[2], entries.stream(), Function.identity()), 
				entries.get(3), entries.get(4));
		
		test._mode = ServerDuplicateCounter.UniquenessPriority.ON_SERVER_UNIQUE;
		assert ServerDuplicateCounter.checkStream(test.getMostUnique(players[2], entries.stream(), Function.identity())
				);
		
		JojoMod.getLogger().debug("You are not a complete dumbass, congrats!!");
	}
	
	public static <T> boolean checkStream(Stream<T> stream, T... assertValues) {
		Set<T> filtered = stream.collect(Collectors.toSet());
		Set<T> asserted = Arrays.stream(assertValues).collect(Collectors.toSet());
		if (filtered.size() != asserted.size()) return false;
		for (T filteredElem : filtered) {
			if (!asserted.contains(filteredElem)) return false;
		}
		return true;
	}
}
