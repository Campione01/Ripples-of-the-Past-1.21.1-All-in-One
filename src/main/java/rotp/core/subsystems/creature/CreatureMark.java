package rotp.core.subsystems.creature;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

/**
 * What a creature's owner sees of it (attachment {@code jojo_ripples:creature_mark}, never saved, synced to the players
 * who see the creature; a client draws it only for its own player): its theme colour, and where it hides when it is
 * disguised (a block, or an entity by network id).
 */
@ApiStatus.Internal
public record CreatureMark(UUID owner, int rgb, boolean disguised, @Nullable BlockPos hidingBlock, int hidingEntity) {
	public static final CreatureMark NONE = new CreatureMark(new UUID(0L, 0L), 0, false, null, -1);

	/** The marked entities a client was told of; read by the client's outline renderer. */
	private static final Set<Entity> CLIENT_MARKED = Collections.newSetFromMap(new WeakHashMap<>());

	public static final AttachmentSyncHandler<CreatureMark> SYNC = new AttachmentSyncHandler<>() {
		@Override
		public void write(RegistryFriendlyByteBuf buf, CreatureMark mark, boolean initialSync) {
			buf.writeUUID(mark.owner());
			buf.writeInt(mark.rgb());
			buf.writeBoolean(mark.disguised());
			buf.writeBoolean(mark.hidingBlock() != null);
			if (mark.hidingBlock() != null) {
				buf.writeBlockPos(mark.hidingBlock());
			}
			buf.writeVarInt(mark.hidingEntity() + 1);
		}

		@Override
		public CreatureMark read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf, @Nullable CreatureMark previous) {
			UUID owner = buf.readUUID();
			int rgb = buf.readInt();
			boolean disguised = buf.readBoolean();
			BlockPos block = buf.readBoolean() ? buf.readBlockPos() : null;
			int entity = buf.readVarInt() - 1;
			if (holder instanceof Entity marked) {
				synchronized (CLIENT_MARKED) {
					CLIENT_MARKED.add(marked);
				}
			}
			return new CreatureMark(owner, rgb, disguised, block, entity);
		}
	};

	/** Whether a client was told of any marked entity it may still hold: the renderer's check, without a copy. */
	public static boolean hasClientMarked() {
		synchronized (CLIENT_MARKED) {
			return !CLIENT_MARKED.isEmpty();
		}
	}

	/** The entities a client holds marks for (some may have lost theirs since); a copy. */
	public static Set<Entity> clientMarked() {
		synchronized (CLIENT_MARKED) {
			return Set.copyOf(CLIENT_MARKED);
		}
	}

	public static void forgetClientMarked(Entity entity) {
		synchronized (CLIENT_MARKED) {
			CLIENT_MARKED.remove(entity);
		}
	}

	public static void clearClientMarked() {
		synchronized (CLIENT_MARKED) {
			CLIENT_MARKED.clear();
		}
	}
}
