package rotp.core.subsystems.uniqueness;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.core.api.stand.AppearedStands;
import rotp.core.core.JojoMod;

/**
 * What {@link AppearedStands} speaks for. Always fetched anew: a rewind of the whole world puts another object in its
 * place. Server thread.
 */
@ApiStatus.Internal
public final class AppearedStandsData extends SavedData {
	public static final String FILE_NAME = JojoMod.MOD_ID + "-appeared_stands";
	private static final Factory<AppearedStandsData> FACTORY = new Factory<>(AppearedStandsData::new, AppearedStandsData::load);

	/**
	 * A settings page from before must not take away a later row of the same Stand, hence the token. The creature is the one
	 * that has appeared with it, null for one put here by hand: after a rewind that leaves this list alone it may be back
	 * from before anybody met it.
	 */
	private record Row(UUID token, boolean neverAgain, @Nullable UUID creature) {}

	/**
	 * A creature nobody has met, in the world just now.
	 *
	 * @param giveWay takes its Stand from it, for somebody else has it now
	 */
	public record Place(UUID creature, Runnable giveWay) {}

	private final Map<ResourceLocation, Row> rows = new HashMap<>();
	// by the server and not in the saved data: the creatures that a rewind leaves alone would lose their places with it
	private static final Map<MinecraftServer, Map<ResourceLocation, Place>> PLACES = new WeakHashMap<>();

	public static AppearedStandsData get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
	}

	/** By the Stand of a creature nobody has met, that creature. */
	public static Map<ResourceLocation, Place> places(MinecraftServer server) {
		return PLACES.computeIfAbsent(server, any -> new HashMap<>());
	}

	static void forgetPlaces(MinecraftServer server) {
		PLACES.remove(server);
	}

	/** Whether a creature nobody has met has this Stand or another form of it. */
	public static boolean isPlaceTaken(MinecraftServer server, ResourceLocation standId) {
		return standOfPlace(server, standId) != null;
	}

	/** @return whether the place is this creature's, now or already */
	public static boolean takePlace(MinecraftServer server, ResourceLocation standId, Place place) {
		ResourceLocation taken = standOfPlace(server, standId);
		if (taken != null) {
			return places(server).get(taken).creature().equals(place.creature());
		}
		places(server).put(standId, place);
		return true;
	}

	public static void givePlaceBack(MinecraftServer server, ResourceLocation standId, UUID creature) {
		places(server).computeIfPresent(standId, (stand, place) -> place.creature().equals(creature) ? null : place);
	}

	/** Somebody has this Stand now: the creature nobody has met, if another one, goes without it. */
	static void giveWay(MinecraftServer server, ResourceLocation standId, UUID to) {
		ResourceLocation taken = StandFamilies.isExempt(standId) ? null : standOfPlace(server, standId);
		if (taken != null && !places(server).get(taken).creature().equals(to)) {
			places(server).remove(taken).giveWay().run();
		}
	}

	@Nullable
	private static ResourceLocation standOfPlace(MinecraftServer server, ResourceLocation standId) {
		Map<ResourceLocation, Place> places = places(server);
		if (places.containsKey(standId)) {
			return standId;
		}
		ResourceLocation identity = StandFamilies.identityOf(standId);
		return places.keySet().stream().filter(stand -> StandFamilies.identityOf(stand).equals(identity)).findFirst().orElse(null);
	}

	public Set<ResourceLocation> listed() {
		return new TreeSet<>(rows.keySet());
	}

	public boolean isListed(ResourceLocation standId) {
		return rows.containsKey(standId);
	}

	public boolean isNeverAgain(ResourceLocation standId) {
		Row row = rows.get(standId);
		return row != null && row.neverAgain();
	}

	/** Whether the list has this Stand by somebody else than this creature. */
	public boolean isListedForAnother(ResourceLocation standId, UUID creature) {
		Row row = rows.get(standId);
		return row != null && !creature.equals(row.creature());
	}

	public boolean add(ResourceLocation standId, boolean neverAgain, @Nullable UUID creature) {
		Row before = rows.get(standId);
		if (before != null && (before.neverAgain() || !neverAgain)) {
			return false;
		}
		// a new token here too: a page that showed the ordinary row does not take off one that is to stay
		rows.put(standId, new Row(UUID.randomUUID(), neverAgain, creature));
		setDirty();
		return true;
	}

	public boolean takeOff(ResourceLocation standId) {
		boolean listed = rows.remove(standId) != null;
		if (listed) {
			setDirty();
		}
		return listed;
	}

	/** The rows of the settings page, {@code stand#UUID}. */
	public List<String> records() {
		return rows.entrySet().stream().map(row -> row.getKey() + "#" + row.getValue().token()).sorted().toList();
	}

	/** Takes off exactly this row of the settings page; nothing for one that is gone or was made anew since. */
	public void removeRecord(String record) {
		int separator = record.lastIndexOf('#');
		ResourceLocation standId = separator > 0 ? ResourceLocation.tryParse(record.substring(0, separator)) : null;
		Row row = standId != null ? rows.get(standId) : null;
		if (row != null && record.equals(standId + "#" + row.token())) {
			takeOff(standId);
		}
	}

	public static AppearedStandsData load(CompoundTag tag, HolderLookup.Provider registries) {
		AppearedStandsData data = new AppearedStandsData();
		CompoundTag saved = tag.getCompound("Stands");
		for (String key : saved.getAllKeys()) {
			ResourceLocation standId = ResourceLocation.tryParse(key);
			CompoundTag row = saved.getCompound(key);
			if (standId != null && row.hasUUID("Token")) {
				data.rows.put(standId, new Row(row.getUUID("Token"), row.getBoolean("NeverAgain"),
						row.hasUUID("Creature") ? row.getUUID("Creature") : null));
			}
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag saved = new CompoundTag();
		rows.forEach((standId, row) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Token", row.token());
			entry.putBoolean("NeverAgain", row.neverAgain());
			if (row.creature() != null) {
				entry.putUUID("Creature", row.creature());
			}
			saved.put(standId.toString(), entry);
		});
		tag.put("Stands", saved);
		return tag;
	}
}
