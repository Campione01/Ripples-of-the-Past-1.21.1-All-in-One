package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Goes through every block entity and entity type of the running game: makes one, gives it something to hold, and tells how
 * the world history would bring it back and what a new one would lack. What it makes does not stay in the world. A type that
 * lacks something can be helped by a data pack tag, see {@link ReloadProof}. Server thread.
 */
public final class HistorySurvey {
	public static final String HEADER = "kind\tmod\ttype\tway\ttrusted\town data\theld but not named by its data\ta new one lacks";

	/** How a type comes back. */
	public enum Way {
		OWN_DATA("1 own data"),
		OUTSIDE("2 own data and what is seen from outside"),
		OBJECT("3 the object itself"),
		LEFT("4 not at all"),
		MAKER("left to whoever makes it"),
		NONE("nothing to bring back");

		private final String text;

		Way(String text) {
			this.text = text;
		}

		/** As it stands in the table. */
		public String text() {
			return text;
		}
	}

	/**
	 * One type's line.
	 *
	 * @param trusted whether the history takes it for proved without a look
	 * @param ownData what its saved data came to when it was read again, looked at all the same if it is trusted
	 * @param unnamed items it shows outside that its saved data does not name: they may be another block's
	 * @param lacks   what a new object made of its copy does not show
	 */
	public record Row(String kind, @Nullable ResourceLocation type, Way way, boolean trusted, String ownData, String unnamed,
			String lacks) {
		public String line() {
			return String.join("\t", kind, type != null ? type.getNamespace() : "", String.valueOf(type), way.text,
					trusted ? "yes" : "no", plain(ownData), plain(unnamed), plain(lacks));
		}

		private static String plain(String text) {
			return text.replaceAll("\\s+", " ");
		}
	}

	/** What was seen of one object, for its line. */
	private static final class Look implements Consumer<Throwable> {
		private final String kind;
		@Nullable private final ResourceLocation type;
		private final boolean trusted;
		private final CompoundTag seen = new CompoundTag();
		private final CompoundTag again = new CompoundTag();
		private boolean made;
		@Nullable private ReloadProof.Known known;
		@Nullable private Throwable failure;

		Look(String kind, @Nullable ResourceLocation type, boolean trusted) {
			this.kind = kind;
			this.type = type;
			this.trusted = trusted;
		}

		@Override
		public void accept(Throwable failure) {
			if (this.failure == null) {
				this.failure = failure;
			}
		}

		Row nothing(Way way, String why) {
			return new Row(kind, type, way, trusted, why(why), "", "");
		}

		private String why(String what) {
			return failure != null ? what + ": " + failure : what;
		}

		/** @param objectOnly whether a new object lacks what is its type's own, whatever it shows */
		Row row(CompoundTag copy, boolean objectOnly, HolderLookup.Provider registries) {
			String lacks = OutsideContents.missing(seen, again, registries);
			Way way = !BlockCopies.inParts(copy) ? made ? Way.OWN_DATA : Way.LEFT
					: !objectOnly && lacks.isEmpty() && known != null && known.verdict() == ReloadProof.Verdict.LOSSY ? Way.OUTSIDE
							: Way.OBJECT;
			String ownData = known == null ? why("cannot be saved") : switch (known.verdict()) {
				case WHOLE -> known.needsLevel() ? "whole, once it knows its level" : "whole";
				case LOSSY -> "loses " + known.lost();
				case UNREADABLE -> "cannot be read: " + known.lost();
			};
			List<ItemStack> unnamed = OutsideContents.beyond(OutsideContents.items(seen, registries, false),
					BlockCopies.items(ownData(copy), registries, false));
			return new Row(kind, type, way, trusted, ownData, String.join(", ", unnamed.stream().map(ItemStack::toString).toList()),
					lacks);
		}
	}

	private HistorySurvey() {}

	/** @param at a place without a block entity: what is made is told that it stands there */
	public static List<Row> run(ServerLevel level, BlockPos at) {
		BlockState there = level.getBlockState(at);
		List<Row> rows = new ArrayList<>();
		// no verdict from play counts here, and none about the odd things put in here counts in play
		ReloadProof.clear();
		try {
			for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
				rows.add(block(type, level, at));
				putBack(level, at, there);
			}
			for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
				rows.add(being(type, level, at));
			}
		}
		finally {
			ReloadProof.clear();
		}
		return rows;
	}

	// Something that shows its contents in its block state sets its block when it is filled.
	private static void putBack(ServerLevel level, BlockPos at, BlockState there) {
		if (level.getBlockState(at) != there) {
			level.removeBlockEntity(at);
			level.setBlock(at, there, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
		}
	}

	private static Row block(BlockEntityType<?> type, ServerLevel level, BlockPos pos) {
		Look look = new Look("block", BlockEntityType.getKey(type), ReloadProof.trusts(type));
		HolderLookup.Provider registries = level.registryAccess();
		BlockState state = type.getValidBlocks().stream().findFirst().map(Block::defaultBlockState).orElse(null);
		BlockEntity object = state != null ? ForeignCode.get(() -> type.create(pos, state), look) : null;
		if (object == null) {
			return look.nothing(Way.NONE, "makes none");
		}
		try {
			if (!ForeignCode.run(() -> object.setLevel(level), look)) {
				return look.nothing(Way.NONE, "does not take its level");
			}
			complete(object, registries);
			OutsideContents.fill(object);
			CompoundTag copy = BlockCopies.take(object, registries, false);
			OutsideContents.read(object, look.seen, registries);
			if (BlockCopies.isPartial(copy)) {
				ForeignCode.run(() -> object.saveWithFullMetadata(registries), look);
			}
			else {
				look.known = ReloadProof.tried(type, pos, state, ownData(copy), registries, level);
			}
			BlockCopies.Made made = BlockCopies.make(new BlockCopies.Place(pos, state, level, false, true), copy, null, null);
			if (made != null) {
				look.made = true;
				lookAgain(made, copy, level, look);
			}
			return look.row(copy, BlockCopies.isPartial(copy), registries);
		}
		finally {
			dispose(object, look);
		}
	}

	// A moving piston has no direction, and cannot be saved, before it has read anything. No failure here is a verdict: the
	// same is asked again when the object is copied.
	private static void complete(BlockEntity object, HolderLookup.Provider registries) {
		if (ForeignCode.get(() -> object.saveWithFullMetadata(registries), failure -> {}) == null) {
			ForeignCode.run(() -> object.loadWithComponents(new CompoundTag(), registries), failure -> {});
		}
	}

	private static void lookAgain(BlockCopies.Made made, CompoundTag copy, ServerLevel level, Look look) {
		try {
			if (ForeignCode.run(() -> made.object().setLevel(level), look)) {
				if (made.settle()) {
					BlockCopies.settle(made.object(), copy, level.registryAccess(), true);
				}
				OutsideContents.read(made.object(), look.again, level.registryAccess());
			}
		}
		finally {
			dispose(made.object(), look);
		}
	}

	// Whatever took note of it when it got its level lets go of it.
	private static void dispose(BlockEntity object, Look look) {
		ForeignCode.run(object::setRemoved, look);
	}

	private static Row being(EntityType<?> type, ServerLevel level, BlockPos at) {
		Look look = new Look("being", EntityType.getKey(type), ReloadProof.trusts(type));
		HolderLookup.Provider registries = level.registryAccess();
		Entity object = ForeignCode.get(() -> type.create(level), look);
		if (object == null) {
			return look.nothing(Way.NONE, "makes none");
		}
		try {
			ForeignCode.run(() -> dress(object, at), look);
			OutsideContents.fill(object);
			CompoundTag copy = EntityCopies.take(object);
			if (copy == null) {
				return type.canSerialize() ? look.nothing(Way.LEFT, "cannot be saved") : look.nothing(Way.MAKER, "never saved");
			}
			OutsideContents.read(object, look.seen, registries);
			Throwable unsaved = OwnData.write(object, new CompoundTag());
			if (unsaved != null) {
				look.failure = unsaved;
			}
			else {
				look.known = ReloadProof.tried(type, ownData(copy), level);
			}
			EntityCopies.Made made = EntityCopies.make(copy, level, false);
			if (made != null) {
				look.made = true;
				OutsideContents.read(made.being(), look.again, registries);
				EntityCopies.dispose(made.being());
			}
			return look.row(copy, EntityCopies.needsObject(copy), registries);
		}
		finally {
			EntityCopies.dispose(object);
		}
	}

	private static void dress(Entity being, BlockPos at) {
		being.setPos(at.getBottomCenter());
		being.setCustomName(Component.literal("survey"));
		if (being instanceof LivingEntity creature) {
			creature.setHealth(creature.getMaxHealth() / 2.0F);
			creature.forceAddEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION), null);
		}
	}

	private static CompoundTag ownData(CompoundTag copy) {
		CompoundTag own = copy.copy();
		own.remove(BlockCopies.PARTS);
		return own;
	}
}
