package rotp.core.subsystems.history.apply;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.google.common.base.Suppliers;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.WorldCopies;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.area.SingleStacks;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.SavedImage;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * What there is only one of, when the whole world goes back: somebody's Stand, in themselves or on a disc. Whoever the
 * rewind leaves as they are keeps the one they have, and it does not come back with whoever or whatever had it at the
 * mark. First it is told who stays, then it is asked about all that comes back, each once. If nobody stays, or whoever
 * does has got no such thing, all comes back as it was and is not even looked at.
 */
final class KeptStands {
	private static final byte[] DISCS_ID = StandDiscItem.PUT_OUT_TAG.getBytes(StandardCharsets.UTF_8);
	private static final String STACK = "stack";

	private final WholeWorldSessionImpl session;
	private final MinecraftServer server;
	private final HolderLookup.Provider registries;
	/** The record of all discs as it is before the rewind, and as it was at the mark. */
	private final StandHolders recordNow;
	private final Supplier<StandHolders> recordThen = Suppliers.memoize(this::recordAtTheMark);

	/** The discs that somebody or something that stays has, by id, with the Stand on each. */
	private final Map<UUID, ResourceLocation> discs = new HashMap<>();
	/** How many Stands of a family those who stay have got since the mark, less those already left out for them. */
	private final Map<ResourceLocation, Integer> got = new HashMap<>();
	/** The discs of the mark that were used since, and whose Stand is with somebody who stays. */
	private final Map<UUID, ResourceLocation> usedUp = new HashMap<>();

	KeptStands(WholeWorldSessionImpl session, MinecraftServer server) {
		this.session = session;
		this.server = server;
		this.registries = server.registryAccess();
		this.recordNow = StandHolders.get(server);
	}

	/** Empty if the mark has none: then every disc counts as made since. */
	private StandHolders recordAtTheMark() {
		LevelImage overworld = session.levels.get(Level.OVERWORLD);
		SavedImage saved = overworld != null ? overworld.savedData.get(StandHolders.FILE_NAME) : null;
		return saved != null && saved.data() != null ? StandHolders.load(saved.data().decode(), registries)
				: new StandHolders();
	}

	// ---- who stays

	/** A player or another being. */
	void stays(Entity entity) {
		CompoundTag now = dataOf(entity);
		if (now == null) {
			return;
		}
		keepDiscs(now);
		EntityImage marked = (entity instanceof ServerPlayer ? session.players : session.ledger.marked)
				.get(entity.getUUID());
		Set<ResourceLocation> before = marked != null ? familiesIn(marked.data().decode()) : Set.of();
		familiesIn(now).stream().filter(family -> !before.contains(family)).forEach(this::hasGot);
	}

	/** A block with something in it; a double chest is named by one of its halves. */
	void stays(GlobalPos place) {
		ServerLevel level = server.getLevel(place.dimension());
		BlockCopy copy = level != null ? WorldCopies.takeBlock(level, place.pos()) : null;
		if (copy != null) {
			keepDiscs(copy.data());
			BlockPos other = Halves.other(copy.pos(), copy.state());
			BlockCopy half = other != null ? WorldCopies.takeBlock(level, other) : null;
			keepDiscs(half != null ? half.data() : null);
		}
	}

	private void keepDiscs(@Nullable CompoundTag now) {
		if (now != null) {
			SingleStacks.discs(now, registries).forEach((disc, stand) -> {
				if (discs.put(disc, stand) == null && !recordThen.get().isOnRecord(disc)) {
					hasGot(StandFamilies.identityOf(stand));
				}
			});
		}
	}

	private void hasGot(ResourceLocation family) {
		got.merge(family, 1, Integer::sum);
	}

	@Nullable
	private static CompoundTag dataOf(Entity entity) {
		return entity instanceof ServerPlayer player ? EntityImages.savePlayer(player) : EntityImages.save(entity);
	}

	private static Set<ResourceLocation> familiesIn(CompoundTag saved) {
		return StandUniqueness.savedStands(saved).stream().map(StandFamilies::identityOf).collect(Collectors.toSet());
	}

	// ---- what comes back

	/** A chunk of the mark as it comes back; the same image if nothing was left out. */
	@Nullable
	ChunkImage without(@Nullable ChunkImage then) {
		ChunkImage comes = then;
		if (then != null && isAnythingKept()) {
			for (Long2ObjectMap.Entry<TagBytes> entry : then.blockEntities.long2ObjectEntrySet()) {
				if (!entry.getValue().contains(DISCS_ID)) {
					continue;
				}
				CompoundTag saved = entry.getValue().decode();
				if (takeDiscsOut(saved)) {
					comes = comes == then ? then.copy() : comes;
					comes.blockEntities.put(entry.getLongKey(), TagBytes.of(saved));
				}
			}
		}
		return comes;
	}

	/**
	 * Somebody of the mark as they come back; the same image if nothing was left out.
	 *
	 * @param now the same one before the rewind, for a Stand they still have is theirs; null if they are gone
	 * @return null for a lying disc that does not come back
	 */
	@Nullable
	EntityImage without(EntityImage then, @Nullable Entity now) {
		if (!isAnythingKept() || got.isEmpty() && !then.data().contains(DISCS_ID)) {
			return then;
		}
		CompoundTag saved = then.data().decode();
		boolean stand = !StandUniqueness.savedStands(saved).isEmpty()
				&& StandUniqueness.takeStandsOut(saved, now != null ? dataOf(now) : null, this::leaveOut);
		if (!takeDiscsOut(saved) && !stand) {
			return then;
		}
		boolean wasTheDisc = EntityType.by(saved).orElse(null) == EntityType.ITEM && !saved.contains("Item");
		return wasTheDisc ? null : new EntityImage(TagBytes.of(saved), then.dimension(), then.vehicle(), then.chunk());
	}

	/** A stack that is given back to whoever had parted with it: a disc may be with somebody else who stays. */
	ItemStack without(ItemStack stack) {
		if (discs.isEmpty()) {
			return stack;
		}
		CompoundTag holder = new CompoundTag();
		// the form alone: a count above that of one slot cannot be saved
		holder.put(STACK, stack.copyWithCount(1).save(registries));
		if (!SingleStacks.takeOutDiscs(holder, registries, (disc, stand) -> discs.containsKey(disc))) {
			return stack;
		}
		return ItemStack.parseOptional(registries, holder.getCompound(STACK)).copyWithCount(stack.getCount());
	}

	private boolean isAnythingKept() {
		return !discs.isEmpty() || !got.isEmpty();
	}

	private boolean takeDiscsOut(CompoundTag then) {
		return SingleStacks.takeOutDiscs(then, registries, (disc, stand) -> {
			if (discs.containsKey(disc)) {
				return true;
			}
			boolean isUsedUp = !recordNow.isOnRecord(disc) && leaveOut(stand);
			if (isUsedUp) {
				usedUp.put(disc, stand);
			}
			return isUsedUp;
		});
	}

	/** Whether this Stand is left out for one of its family that somebody who stays has got. */
	private boolean leaveOut(ResourceLocation stand) {
		ResourceLocation family = StandFamilies.identityOf(stand);
		int left = got.getOrDefault(family, 0);
		if (left > 0) {
			got.put(family, left - 1);
		}
		return left > 0;
	}

	/**
	 * Makes the record of all discs true of those that did not go back with it. That needs no inverse: a record that
	 * stayed says it already, and one that came back with the saved data goes as a whole if the rewind is taken back.
	 */
	void correctTheRecord() {
		StandHolders record = StandHolders.get(server);
		discs.forEach((disc, stand) -> {
			if (recordNow.isOnRecord(disc)) {
				record.putOnDisc(disc, stand);
			}
		});
		usedUp.forEach(record::takeFromDisc);
	}
}
