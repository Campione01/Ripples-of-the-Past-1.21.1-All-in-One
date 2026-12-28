package rotp.core.subsystems.history.area;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.image.EntityImages;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/**
 * Pets on players' shoulders: a piece of the player's data there, and a creature with the same id everywhere else. They are
 * no part of what a place knows of its creatures.
 */
final class ShoulderPets {
	private static final List<String> SHOULDERS = List.of("ShoulderEntityLeft", "ShoulderEntityRight");

	/** @param data the pet as saved data */
	record Carried(ServerPlayer by, CompoundTag data) {}

	/** Who sat at the moment on the shoulder of a player who goes back. */
	private final Set<UUID> then = new HashSet<>();
	private final Map<UUID, Carried> now = new LinkedHashMap<>();

	/** @param goBack the players who go back, as they were at the moment */
	ShoulderPets(List<ServerPlayer> online, List<TrailMoment.Being> goBack) {
		for (ServerPlayer player : online) {
			for (CompoundTag pet : List.of(player.getShoulderEntityLeft(), player.getShoulderEntityRight())) {
				UUID id = EntityImages.uuidOf(pet);
				if (id != null) {
					now.put(id, new Carried(player, pet.copy()));
				}
			}
		}
		for (TrailMoment.Being player : goBack) {
			CompoundTag saved = player.image().data().decode();
			for (String shoulder : SHOULDERS) {
				UUID id = EntityImages.uuidOf(saved.getCompound(shoulder));
				if (id != null) {
					then.add(id);
				}
			}
		}
	}

	/** Whether it comes back on somebody's shoulder. */
	boolean comesOnShoulder(UUID pet) {
		return then.contains(pet);
	}

	/** Who carries it now; null if nobody does. */
	@Nullable
	Carried carried(UUID pet) {
		return now.get(pet);
	}

	Map<UUID, Carried> carried() {
		return now;
	}

	/**
	 * Takes pets off the shoulders of a player as they were.
	 *
	 * @param which asked with a pet's id
	 * @return whether there was one
	 */
	static boolean takeOff(CompoundTag player, Predicate<UUID> which) {
		boolean found = false;
		for (String shoulder : SHOULDERS) {
			UUID id = player.contains(shoulder, Tag.TAG_COMPOUND) ? EntityImages.uuidOf(player.getCompound(shoulder)) : null;
			if (id != null && which.test(id)) {
				player.remove(shoulder);
				found = true;
			}
		}
		return found;
	}
}
