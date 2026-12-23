package rotp.core.subsystems.history.copy;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether a type comes back whole from its saved data. A mod may write what it never reads: the thing then comes back
 * without it and nobody hears of it. So the first copy of each type is read into a trial object that never enters the
 * world, saved again and compared. A later copy that holds something no proof has seen (the first chest was empty) is
 * proved again. The game's own types and those of the core and its add-ons count as proved. Server thread.
 */
public final class ReloadProof {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** Data pack rule: these come back whole, no proof is taken. For a type that must not be made on trial. */
	public static final TagKey<BlockEntityType<?>> TRUSTED_BLOCKS =
			TagKey.create(Registries.BLOCK_ENTITY_TYPE, JojoMod.resLoc("history_reload_is_enough"));
	/** Data pack rule: these lose something no proof can see, so copies of them keep contents and object too. */
	public static final TagKey<BlockEntityType<?>> KEPT_BLOCKS =
			TagKey.create(Registries.BLOCK_ENTITY_TYPE, JojoMod.resLoc("history_keep_object"));
	public static final TagKey<EntityType<?>> TRUSTED_BEINGS =
			TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("history_reload_is_enough"));
	public static final TagKey<EntityType<?>> KEPT_BEINGS =
			TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("history_keep_object"));

	/** A type whose data has new names every time (one per player, say) is not proved for ever. */
	private static final int MAX_PROOFS = 16;

	public enum Verdict {
		WHOLE,
		/** Read without an error, but something did not come back. */
		LOSSY,
		UNREADABLE
	}

	/** What is known of one type in this server run. */
	public static final class Known {
		private Verdict verdict = Verdict.WHOLE;
		private boolean needsLevel;
		private final boolean trusted;
		@Nullable private CompoundTag empty;
		private final Seen seen = new Seen();
		private int proofs;
		private String lost = "";

		private Known(boolean trusted) {
			this.trusted = trusted;
		}

		public Verdict verdict() {
			return verdict;
		}

		/** Whether the type reads its data only (or better) when it knows its level. */
		public boolean needsLevel() {
			return needsLevel;
		}

		/** What did not come back, for a log line or a table. */
		public String lost() {
			return lost;
		}

		private boolean covers(CompoundTag saved) {
			return trusted || proofs >= MAX_PROOFS || verdict == Verdict.UNREADABLE || seen.covers(saved, empty, true);
		}
	}

	/** The names that held something in a proved copy. */
	private static final class Seen {
		@Nullable private Map<String, Seen> below;

		private boolean covers(CompoundTag saved, @Nullable CompoundTag empty, boolean top) {
			for (String key : saved.getAllKeys()) {
				if (top && !Loss.isContent(key)) {
					continue;
				}
				Tag value = saved.get(key);
				Tag blank = empty != null ? empty.get(key) : null;
				Seen known = below != null ? below.get(key) : null;
				if (known == null) {
					if (!Loss.isBlank(value) && !value.equals(blank)) {
						return false;
					}
				}
				else if (value instanceof CompoundTag compound) {
					if (!isStack(compound) && !known.covers(compound, blank instanceof CompoundTag tag ? tag : null, false)) {
						return false;
					}
				}
				else if (value instanceof ListTag list) {
					for (Tag element : list) {
						if (element instanceof CompoundTag compound && !isStack(compound) && !known.covers(compound, null, false)) {
							return false;
						}
					}
				}
			}
			return true;
		}

		private void add(CompoundTag saved, @Nullable CompoundTag empty, boolean top) {
			for (String key : saved.getAllKeys()) {
				Tag value = saved.get(key);
				Tag blank = empty != null ? empty.get(key) : null;
				if (top && !Loss.isContent(key) || Loss.isBlank(value) || value.equals(blank)) {
					continue;
				}
				if (below == null) {
					below = new HashMap<>();
				}
				Seen known = below.computeIfAbsent(key, name -> new Seen());
				if (value instanceof CompoundTag compound && !isStack(compound)) {
					known.add(compound, blank instanceof CompoundTag tag ? tag : null, false);
				}
				else if (value instanceof ListTag list) {
					for (Tag element : list) {
						if (element instanceof CompoundTag compound && !isStack(compound)) {
							known.add(compound, null, false);
						}
					}
				}
			}
		}
	}

	private interface Trial {
		/** Reads the data into a new object and writes it again. */
		CompoundTag again(@Nullable CompoundTag saved, boolean levelFirst);
	}

	private static final Map<Object, Known> KNOWN = new IdentityHashMap<>();

	private ReloadProof() {}

	/** For a new server: registries, data packs and mods' own state may differ. */
	public static void clear() {
		KNOWN.clear();
	}

	/**
	 * @param saved what an object of the type wrote just now
	 * @param level null while nothing around the block may be asked: no proof is taken then
	 * @return null if this data needs a proof that cannot be taken now
	 */
	@Nullable
	public static Known of(BlockEntityType<?> type, BlockPos pos, BlockState state, CompoundTag saved,
			HolderLookup.Provider registries, @Nullable ServerLevel level) {
		Known known = known(type);
		if (!known.covers(saved)) {
			if (level == null) {
				return null;
			}
			prove(known, BlockEntityType.getKey(type), type, saved, blockTrial(type, pos, state, registries, level));
		}
		return known;
	}

	private static Known known(BlockEntityType<?> type) {
		return KNOWN.computeIfAbsent(type, key -> {
			var holder = BuiltInRegistries.BLOCK_ENTITY_TYPE.wrapAsHolder(type);
			return begin(BlockEntityType.getKey(type), holder.is(TRUSTED_BLOCKS), holder.is(KEPT_BLOCKS));
		});
	}

	private static Trial blockTrial(BlockEntityType<?> type, BlockPos pos, BlockState state, HolderLookup.Provider registries,
			ServerLevel level) {
		return (data, levelFirst) -> {
			BlockEntity trial = type.create(pos, state);
			if (trial == null) {
				throw new IllegalStateException("the type made no block entity");
			}
			if (levelFirst) {
				trial.setLevel(level);
			}
			if (data != null) {
				trial.loadWithComponents(data, registries);
			}
			return saveTrial(trial, registries, level);
		};
	}

	// The game gives a loaded block entity its level before it ever saves it.
	private static CompoundTag saveTrial(BlockEntity trial, HolderLookup.Provider registries, ServerLevel level) {
		if (!trial.hasLevel()) {
			// a failure here is no verdict yet: the same is asked again right below
			CompoundTag saved = ForeignCode.get(() -> trial.saveWithFullMetadata(registries), failure -> {});
			if (saved != null) {
				return saved;
			}
			trial.setLevel(level);
		}
		return trial.saveWithFullMetadata(registries);
	}

	/** @param saved an entity's saved data with its type id; its place, riders and attachments are no part of a proof */
	public static Known of(EntityType<?> type, CompoundTag saved, ServerLevel level) {
		Known known = known(type);
		if (!known.covers(saved)) {
			prove(known, EntityType.getKey(type), type, saved, beingTrial(type, saved.get(EntityCopies.POSITION), level));
		}
		return known;
	}

	private static Known known(EntityType<?> type) {
		return KNOWN.computeIfAbsent(type,
				key -> begin(EntityType.getKey(type), type.is(TRUSTED_BEINGS), type.is(KEPT_BEINGS)));
	}

	/** @param place where it stands: one that hangs on a block reads nothing far from it, and takes its place from it */
	private static Trial beingTrial(EntityType<?> type, @Nullable Tag place, ServerLevel level) {
		return (data, levelFirst) -> {
			Entity trial = type.create(level);
			if (trial == null) {
				throw new IllegalStateException("the type made no entity");
			}
			try {
				if (data != null) {
					if (place != null) {
						data.put(EntityCopies.POSITION, place.copy());
					}
					require(OwnData.read(trial, data, false));
				}
				CompoundTag again = new CompoundTag();
				require(OwnData.write(trial, again));
				return again;
			}
			finally {
				EntityCopies.dispose(trial);
			}
		};
	}

	/** Whether the type counts as proved without a look. */
	static boolean trusts(BlockEntityType<?> type) {
		return trusts(known(type));
	}

	static boolean trusts(EntityType<?> type) {
		return trusts(known(type));
	}

	private static boolean trusts(Known known) {
		return known.trusted && known.verdict == Verdict.WHOLE;
	}

	/** The look itself, for a table: at a trusted type too, and without a word to those who copy. */
	static Known tried(BlockEntityType<?> type, BlockPos pos, BlockState state, CompoundTag saved,
			HolderLookup.Provider registries, ServerLevel level) {
		Known known = new Known(false);
		prove(known, saved, true, blockTrial(type, pos, state, registries, level));
		return known;
	}

	static Known tried(EntityType<?> type, CompoundTag saved, ServerLevel level) {
		Known known = new Known(false);
		prove(known, saved, false, beingTrial(type, saved.get(EntityCopies.POSITION), level));
		return known;
	}

	private static void require(@Nullable Throwable failure) {
		if (failure != null) {
			throw new IllegalStateException(failure);
		}
	}

	private static Known begin(@Nullable ResourceLocation id, boolean trustedByRule, boolean keptByRule) {
		if (keptByRule) {
			Known known = new Known(true);
			known.verdict = Verdict.LOSSY;
			known.lost = "something, says a data pack rule";
			return known;
		}
		return new Known(trustedByRule || id != null
				&& (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) || ForeignMotion.awareMod(id.getNamespace())));
	}

	private static void prove(Known known, @Nullable ResourceLocation id, Object type, CompoundTag saved, Trial trial) {
		Verdict before = known.verdict;
		Throwable failure = prove(known, saved, type instanceof BlockEntityType, trial);
		if (known.verdict == before) {
			return;
		}
		if (known.verdict == Verdict.UNREADABLE) {
			LogOnce.warn(LOGGER, type, "World history: {} cannot be read from its own saved data. Its copies keep what can be "
					+ "seen from outside and the object itself", id, failure);
		}
		else {
			LogOnce.warn(LOGGER, type, "World history: {} comes back from its own saved data without {}. Its copies keep what "
					+ "can be seen from outside and the object itself", id, known.lost);
		}
	}

	/**
	 * @param byLevel for a block entity: whether to try once more with the level known before the data is read
	 * @return the first failure, if there was one
	 */
	@Nullable
	private static Throwable prove(Known known, CompoundTag saved, boolean byLevel, Trial trial) {
		Throwable[] failure = new Throwable[1];
		if (known.proofs++ == 0) {
			known.empty = ForeignCode.get(() -> trial.again(null, false), error -> {});
		}
		CompoundTag comparable = byLevel ? saved : comparableBeing(saved);
		List<Loss.Lost> plain = known.needsLevel ? null : attempt(known, comparable, trial, false, failure);
		List<Loss.Lost> level = byLevel && (plain == null || !plain.isEmpty())
				? attempt(known, comparable, trial, true, failure) : null;
		known.seen.add(saved, known.empty, true);
		boolean better = level != null && (plain == null || level.size() < plain.size());
		known.needsLevel |= better;
		List<Loss.Lost> best = better ? level : plain;
		Verdict verdict = best == null ? Verdict.UNREADABLE : best.isEmpty() ? Verdict.WHOLE : Verdict.LOSSY;
		if (verdict.compareTo(known.verdict) > 0) {
			known.verdict = verdict;
			known.lost = best == null ? String.valueOf(failure[0]) : Loss.describe(best);
		}
		return failure[0];
	}

	// a trial object is another being, and the game itself forgets a motion that is too fast
	private static CompoundTag comparableBeing(CompoundTag saved) {
		CompoundTag being = saved.copy();
		being.remove("Passengers");
		being.remove(Entity.ATTACHMENTS_NBT_KEY);
		being.remove("UUID");
		being.remove("Motion");
		being.remove(EntityCopies.POSITION);
		return being;
	}

	@Nullable
	private static List<Loss.Lost> attempt(Known known, CompoundTag saved, Trial trial, boolean levelFirst,
			Throwable[] failure) {
		CompoundTag again = ForeignCode.get(() -> trial.again(saved.copy(), levelFirst), error -> {
			if (failure[0] == null) {
				failure[0] = error;
			}
		});
		return again != null ? Loss.between(saved, again, known.empty) : null;
	}

	/** An item with its count: what is in it is the item's business, not the holder's. */
	static boolean isStack(CompoundTag tag) {
		return tag.contains("id", Tag.TAG_STRING)
				&& (tag.contains("count", Tag.TAG_ANY_NUMERIC) || tag.contains("Count", Tag.TAG_ANY_NUMERIC));
	}
}
