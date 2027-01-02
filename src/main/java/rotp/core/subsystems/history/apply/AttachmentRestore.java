package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.BodyTraces;
import rotp.core.subsystems.timestop.TimeStopRedstoneHold;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Brings a holder's saved data attachments to a saved form. Reading attachments only adds and replaces, so the types
 * the target does not name are removed first.
 */
public final class AttachmentRestore {
	private AttachmentRestore() {}

	/**
	 * @param now    the holder's attachments as saved right now; null if none
	 * @param target what they shall be; null for none
	 * @param reader reads a saved form into the holder (the holder's own way to do it)
	 * @param skip   attachment ids to leave as they are
	 * @return whether anything was changed
	 */
	public static boolean restore(IAttachmentHolder holder, @Nullable CompoundTag now, @Nullable CompoundTag target,
			Consumer<CompoundTag> reader, Predicate<String> skip) {
		boolean changed = removeAbsent(holder, now, target, skip);
		if (target != null) {
			CompoundTag toRead = new CompoundTag();
			for (String id : target.getAllKeys()) {
				if (!skip.test(id) && (now == null || !Objects.equals(now.get(id), target.get(id)))) {
					toRead.put(id, target.get(id).copy());
				}
			}
			if (!toRead.isEmpty()) {
				reader.accept(toRead);
				sync(holder, toRead.getAllKeys());
				changed = true;
			}
		}
		if (changed && holder instanceof LevelChunk chunk && chunk.getLevel() instanceof ServerLevel level) {
			TimeStopRedstoneHold.reindex(level, chunk);
		}
		return changed;
	}

	/**
	 * Removes the saved attachments the holder has now and the target does not name; what one of them put on a living body
	 * goes first ({@link BodyTraces}).
	 */
	public static boolean removeAbsent(IAttachmentHolder holder, @Nullable CompoundTag now, @Nullable CompoundTag target) {
		return removeAbsent(holder, now, target, id -> false);
	}

	private static boolean removeAbsent(IAttachmentHolder holder, @Nullable CompoundTag now, @Nullable CompoundTag target,
			Predicate<String> skip) {
		if (now == null) {
			return false;
		}
		boolean changed = false;
		for (String id : List.copyOf(now.getAllKeys())) {
			if ((target == null || !target.contains(id)) && !skip.test(id)) {
				AttachmentType<?> type = typeOf(id);
				if (type != null) {
					if (holder instanceof LivingEntity body && body.getExistingDataOrNull(type) instanceof BodyTraces traces) {
						traces.onBodyPutBack(body);
					}
					holder.removeData(type);
					changed = true;
				}
			}
		}
		return changed;
	}

	/** Sends the named attachments to the clients that keep a copy; a type without a client copy sends nothing. */
	public static void sync(IAttachmentHolder holder, Iterable<String> ids) {
		List<AttachmentType<?>> types = new ArrayList<>();
		for (String id : ids) {
			AttachmentType<?> type = typeOf(id);
			if (type != null) {
				types.add(type);
			}
		}
		for (AttachmentType<?> type : types) {
			holder.syncData(type);
		}
	}

	@Nullable
	private static AttachmentType<?> typeOf(String id) {
		ResourceLocation location = ResourceLocation.tryParse(id);
		return location != null ? NeoForgeRegistries.ATTACHMENT_TYPES.get(location) : null;
	}
}
