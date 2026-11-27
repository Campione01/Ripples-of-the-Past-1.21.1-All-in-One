package rotp.core.api.entity;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.init.ModDataAttachmentTypes;

/** Definitions for specific weaknesses and persistent, per-entity suppression of those weaknesses. */
public final class EntityWeaknesses {
	private static final Map<ResourceLocation, Definition> DEFINITIONS = new ConcurrentHashMap<>();

	private EntityWeaknesses() {}

	/** A stable identifier and display name for one degree of suppression. */
	public record Grade(ResourceLocation id, Component name) {
		public Grade {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(name, "name");
		}
	}

	/**
	 * The predicate describes the innate weakness independently of its suppression and temporary protection.
	 * Grades are in increasing order of strength. The optional callback runs on a changed write and can
	 * clear a lingering consequence of the weakness. The owner implements the grade at the gameplay check.
	 */
	public record Definition(ResourceLocation id, Component name, Predicate<LivingEntity> applies,
			List<Grade> grades, @Nullable BiConsumer<LivingEntity, ResourceLocation> onSuppressed) {
		public Definition(ResourceLocation id, Component name, Predicate<LivingEntity> applies, List<Grade> grades) {
			this(id, name, applies, grades, null);
		}

		public Definition {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(applies, "applies");
			grades = List.copyOf(grades);
			if (grades.isEmpty() || grades.stream().map(Grade::id).distinct().count() != grades.size()) {
				throw new IllegalArgumentException("A weakness needs at least one grade with a distinct ID");
			}
		}

		public boolean hasGrade(ResourceLocation grade) {
			return grades.stream().anyMatch(entry -> entry.id().equals(grade));
		}
	}

	/** Register during mod initialization on both sides. The IDs are independent of the load order. */
	public static void register(Definition definition) {
		if (DEFINITIONS.putIfAbsent(definition.id(), definition) != null) {
			throw new IllegalStateException("Duplicate entity weakness: " + definition.id());
		}
	}

	@Nullable
	public static Definition definition(ResourceLocation id) {
		return DEFINITIONS.get(id);
	}

	public static List<Definition> definitions() {
		return DEFINITIONS.values().stream().sorted(Comparator.comparing(Definition::id)).toList();
	}

	/** Include weaknesses an entity already has suppressed, so a caller can offer upgrades. */
	public static List<Definition> applicable(LivingEntity entity) {
		return definitions().stream().filter(definition -> definition.applies().test(entity)).toList();
	}

	/** Saved records, including dormant ones and records from an absent add-on. Server-authoritative. */
	public static Map<ResourceLocation, ResourceLocation> recorded(LivingEntity entity) {
		CompoundTag data = entity.getExistingDataOrNull(ModDataAttachmentTypes.WEAKNESS_SUPPRESSIONS.get());
		if (data == null) {
			return Map.of();
		}
		Map<ResourceLocation, ResourceLocation> records = new LinkedHashMap<>();
		for (String key : data.getAllKeys()) {
			ResourceLocation id = ResourceLocation.tryParse(key);
			ResourceLocation grade = ResourceLocation.tryParse(data.getString(key));
			if (id != null && grade != null) {
				records.put(id, grade);
			}
		}
		return Map.copyOf(records);
	}

	/** The currently effective suppression. A change of race can put a saved suppression to sleep. */
	@Nullable
	public static ResourceLocation activeGrade(LivingEntity entity, ResourceLocation id) {
		CompoundTag data = entity.getExistingDataOrNull(ModDataAttachmentTypes.WEAKNESS_SUPPRESSIONS.get());
		if (data == null) {
			return null;
		}
		ResourceLocation grade = ResourceLocation.tryParse(data.getString(id.toString()));
		Definition definition = DEFINITIONS.get(id);
		return grade != null && definition != null && definition.hasGrade(grade) && definition.applies().test(entity)
				? grade : null;
	}

	/**
	 * Writes a registered, applicable grade on the logical server. The caller owns gameplay authorization and price.
	 * An identical write succeeds without running the callback again.
	 */
	public static boolean setSuppression(LivingEntity entity, ResourceLocation id, ResourceLocation grade) {
		Definition definition = DEFINITIONS.get(id);
		if (entity.level().isClientSide() || definition == null || !definition.hasGrade(grade)
				|| !definition.applies().test(entity)) {
			return false;
		}
		var type = ModDataAttachmentTypes.WEAKNESS_SUPPRESSIONS.get();
		CompoundTag previous = entity.getExistingDataOrNull(type);
		String key = id.toString();
		String value = grade.toString();
		if (previous != null && value.equals(previous.getString(key))) {
			return true;
		}
		CompoundTag next = previous == null ? new CompoundTag() : previous.copy();
		next.putString(key, value);
		entity.setData(type, next);
		if (definition.onSuppressed() != null) {
			definition.onSuppressed().accept(entity, grade);
		}
		return true;
	}

	/** Clears a saved suppression, including grades that are currently dormant. */
	public static boolean clearSuppression(LivingEntity entity, ResourceLocation id) {
		if (entity.level().isClientSide()) {
			return false;
		}
		var type = ModDataAttachmentTypes.WEAKNESS_SUPPRESSIONS.get();
		CompoundTag previous = entity.getExistingDataOrNull(type);
		String key = id.toString();
		if (previous == null || !previous.contains(key)) {
			return false;
		}
		CompoundTag next = previous.copy();
		next.remove(key);
		if (next.isEmpty()) {
			entity.removeData(type);
		}
		else {
			entity.setData(type, next);
		}
		return true;
	}
}
