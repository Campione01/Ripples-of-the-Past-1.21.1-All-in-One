package rotp.core.subsystems.history.image;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.mixin.history.AttachmentHolderHistoryAccessor;
import rotp.core.mixin.history.AttachmentTypeHistoryAccessor;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.util.mod.LogOnce;

/** Selective attachment capture and preservation for history. */
public final class AttachmentHistory {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final String KEY = AttachmentHolder.ATTACHMENTS_NBT_KEY;

	private AttachmentHistory() {}

	/** Reads only the eligible serializable attachments, without invoking serializers for kept IDs. */
	@Nullable
	public static CompoundTag sample(AttachmentHolder holder, HolderLookup.Provider registries, Predicate<String> keep) {
		CompoundTag captured = new CompoundTag();
		for (var entry : attached(holder).entrySet()) {
			ResourceLocation key = NeoForgeRegistries.ATTACHMENT_TYPES.getKey(entry.getKey());
			if (key == null || keep.test(key.toString())) {
				continue;
			}
			Tag value = ForeignCode.get(() -> write(entry.getKey(), entry.getValue(), registries),
					failure -> LogOnce.warn(LOGGER, entry.getKey(),
							"World history: the attachment {} cannot be saved and is left out", key, failure));
			if (value != null) {
				captured.put(key.toString(), value);
			}
		}
		return captured.isEmpty() ? null : captured;
	}

	@Nullable
	@SuppressWarnings("unchecked")
	private static <T> Tag write(AttachmentType<T> type, Object value, HolderLookup.Provider registries) {
		var serializer = access(type).jojo_ripples$historySerializer();
		return serializer != null ? serializer.write((T) value, registries) : null;
	}

	private static Map<AttachmentType<?>, Object> attached(AttachmentHolder holder) {
		var data = ((AttachmentHolderHistoryAccessor) holder).jojo_ripples$historyAttachments();
		return data != null ? data : Map.of();
	}

	@SuppressWarnings("unchecked")
	private static <T> AttachmentTypeHistoryAccessor<T> access(AttachmentType<T> type) {
		return (AttachmentTypeHistoryAccessor<T>) (Object) type;
	}

	/** Removes kept IDs from attachment data decoded from an existing mark. */
	@Nullable
	public static CompoundTag omitKept(@Nullable CompoundTag data, Predicate<String> keep) {
		if (data == null) {
			return null;
		}
		for (String id : List.copyOf(data.getAllKeys())) {
			if (keep.test(id)) {
				data.remove(id);
			}
		}
		return data.isEmpty() ? null : data;
	}

	public static CompoundTag playerSnapshot(CompoundTag saved) {
		return withoutAttachments(saved, HistoryPreservation::isPlayerAttachmentKept);
	}

	public static CompoundTag entitySnapshot(CompoundTag saved) {
		return withoutAttachments(saved, HistoryPreservation::isEntityAttachmentKept);
	}

	private static CompoundTag withoutAttachments(CompoundTag saved, Predicate<String> keep) {
		CompoundTag data = saved.getCompound(KEY);
		if (data.getAllKeys().stream().noneMatch(keep)) {
			return saved;
		}
		CompoundTag snapshot = saved.copy();
		if (omitKept(snapshot.getCompound(KEY), keep) == null) {
			snapshot.remove(KEY);
		}
		return snapshot;
	}

	/** The current file or player supplies kept values, including the absence of a key. */
	public static void keepPlayerData(CompoundTag historical, @Nullable CompoundTag current) {
		mergeKept(historical, current != null ? current.getCompound(KEY) : null,
				HistoryPreservation::isPlayerAttachmentKept);
	}

	/** Of these attachments, named by their IDs, the current values count, the absence of one included. */
	public static void keepCurrent(CompoundTag historical, CompoundTag current, Set<String> ids) {
		mergeKept(historical, current.getCompound(KEY), ids::contains);
	}

	/** Only kept values are written when an entity leaves memory. */
	@Nullable
	public static CompoundTag sampleKeptEntityData(Entity entity) {
		return sample(entity, entity.registryAccess(), id -> !HistoryPreservation.isEntityAttachmentKept(id));
	}

	/**
	 * The kept values in an entity's saved data, in the form {@link #keepEntityData} takes as the last observed ones; null
	 * if there are none.
	 */
	@Nullable
	public static TagBytes keptEntityData(CompoundTag saved) {
		CompoundTag kept = omitKept(saved.getCompound(KEY).copy(), id -> !HistoryPreservation.isEntityAttachmentKept(id));
		return kept != null ? TagBytes.of(kept) : null;
	}

	public static void keepEntityData(CompoundTag historical, @Nullable CompoundTag current,
			@Nullable TagBytes lastObserved) {
		CompoundTag present = current != null ? current.getCompound(KEY)
				: lastObserved != null ? lastObserved.decode() : null;
		mergeKept(historical, present, HistoryPreservation::isEntityAttachmentKept);
	}

	private static void mergeKept(CompoundTag historical, @Nullable CompoundTag present, Predicate<String> keep) {
		CompoundTag target = historical.getCompound(KEY);
		omitKept(target, keep);
		if (present != null) {
			for (String id : present.getAllKeys()) {
				if (keep.test(id)) {
					target.put(id, present.get(id).copy());
				}
			}
		}
		if (target.isEmpty()) {
			historical.remove(KEY);
		}
		else {
			historical.put(KEY, target);
		}
	}

	/** The game normally transfers only serialized attachments to a replacement player. */
	public static void keepTransientPlayerData(ServerPlayer original, ServerPlayer replacement) {
		Set<AttachmentType<?>> types = new HashSet<>(attached(original).keySet());
		types.addAll(attached(replacement).keySet());
		for (AttachmentType<?> type : types) {
			ResourceLocation id = NeoForgeRegistries.ATTACHMENT_TYPES.getKey(type);
			if (id != null && HistoryPreservation.isPlayerAttachmentKept(id.toString())
					&& access(type).jojo_ripples$historySerializer() == null) {
				transferTransient(type, original, replacement);
			}
		}
	}

	private static <T> void transferTransient(AttachmentType<T> type, ServerPlayer original, ServerPlayer replacement) {
		T current = original.getExistingDataOrNull(type);
		if (current != null) {
			replacement.setData(type, current);
		}
		else if (replacement.hasData(type)) {
			replacement.removeData(type);
		}
	}
}
