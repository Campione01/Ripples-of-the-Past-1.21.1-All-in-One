package rotp.core.subsystems.uniqueness;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.core.core.JojoMod;

/**
 * The Stands of the world's creatures, kept for those in unloaded chunks too: what {@link PlayerStandRegistry} is for
 * players. {@link CreatureStands} says who stands in it. Changed on the server thread only; readers get an immutable map.
 */
public final class CreatureStandRegistry extends SavedData {
	public static final String FILE_NAME = JojoMod.MOD_ID + "-creature_stands";
	private static final Factory<CreatureStandRegistry> FACTORY = new Factory<>(CreatureStandRegistry::new, CreatureStandRegistry::load);

	/**
	 * @param kind       the id of its entity type
	 * @param lastSeen   a place in the chunk it is in, or was in when that was unloaded: it is looked for there
	 * @param withPlayer it left the world with the player who rode it and comes back with them, wherever that is
	 */
	public record Row(Set<ResourceLocation> stands, ResourceLocation kind, ResourceKey<Level> dimension, BlockPos lastSeen,
			boolean withPlayer) {
		public Row {
			stands = Collections.unmodifiableSet(new LinkedHashSet<>(stands));
		}

		static Row of(Mob mob, Set<ResourceLocation> stands) {
			return new Row(stands, BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()), mob.level().dimension(), mob.blockPosition(),
					mob.getRemovalReason() == Entity.RemovalReason.UNLOADED_WITH_PLAYER);
		}
	}

	private volatile Map<UUID, Row> rows = Map.of();

	public static CreatureStandRegistry get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE_NAME);
	}

	public Map<UUID, Row> rows() {
		return rows;
	}

	@Nullable
	public Row row(UUID creature) {
		return rows.get(creature);
	}

	/** @param row null takes the creature out */
	void put(UUID creature, @Nullable Row row) {
		if (row == null ? !rows.containsKey(creature) : row.equals(rows.get(creature))) {
			return;
		}
		Map<UUID, Row> changed = new LinkedHashMap<>(rows);
		if (row == null) {
			changed.remove(creature);
		}
		else {
			changed.put(creature, row);
		}
		rows = Collections.unmodifiableMap(changed);
		setDirty();
	}

	public static CreatureStandRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
		CreatureStandRegistry registry = new CreatureStandRegistry();
		Map<UUID, Row> loaded = new LinkedHashMap<>();
		for (Tag element : tag.getList("Creatures", Tag.TAG_COMPOUND)) {
			CompoundTag entry = (CompoundTag) element;
			Set<ResourceLocation> stands = new LinkedHashSet<>();
			for (Tag stand : entry.getList("Stands", Tag.TAG_STRING)) {
				ResourceLocation id = ResourceLocation.tryParse(stand.getAsString());
				if (id != null) {
					stands.add(id);
				}
			}
			ResourceLocation kind = ResourceLocation.tryParse(entry.getString("Kind"));
			ResourceLocation dimension = ResourceLocation.tryParse(entry.getString("Dimension"));
			if (entry.hasUUID("Creature") && !stands.isEmpty() && kind != null && dimension != null) {
				loaded.put(entry.getUUID("Creature"), new Row(stands, kind, ResourceKey.create(Registries.DIMENSION, dimension),
						BlockPos.of(entry.getLong("LastSeen")), entry.getBoolean("WithPlayer")));
			}
		}
		registry.rows = Collections.unmodifiableMap(loaded);
		return registry;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag creatures = new ListTag();
		rows.forEach((creature, row) -> {
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Creature", creature);
			ListTag stands = new ListTag();
			row.stands().forEach(stand -> stands.add(StringTag.valueOf(stand.toString())));
			entry.put("Stands", stands);
			entry.putString("Kind", row.kind().toString());
			entry.putString("Dimension", row.dimension().location().toString());
			entry.putLong("LastSeen", row.lastSeen().asLong());
			entry.putBoolean("WithPlayer", row.withPlayer());
			creatures.add(entry);
		});
		tag.put("Creatures", creatures);
		return tag;
	}
}
