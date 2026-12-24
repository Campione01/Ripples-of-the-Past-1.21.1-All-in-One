package rotp.core.gametest;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * Blocks and creatures of "another mod" that fail the world history in each way a real one can. They are registered
 * under a namespace of their own, because the core takes its own types for proved. Only in the core's GameTest server.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class HistoryDoubles {
	static final String NAMESPACE = "history_doubles";

	enum BoxFault {
		NONE,
		/** Throws after it has written a part of its data. */
		SAVING_THROWS,
		/** Throws at once: only its contents are to be had, from outside. */
		SAVES_NOTHING,
		LOADING_THROWS,
		/** Writes its contents and never reads them. */
		FORGETS_CONTENTS,
		/** Cannot be read before it knows its level. */
		NEEDS_LEVEL
	}

	enum CreatureFault {
		SAVING_THROWS,
		LOADING_THROWS,
		/** Writes its mood and never reads it. */
		FORGETS_MOOD,
		NEVER_SAVED
	}

	private static final Map<BoxFault, BlockEntityType<Box>> BOXES = new EnumMap<>(BoxFault.class);
	private static final Map<BoxFault, Block> BOX_BLOCKS = new EnumMap<>(BoxFault.class);
	private static final Map<CreatureFault, EntityType<Creature>> CREATURES = new EnumMap<>(CreatureFault.class);
	private static EntityType<Boss> bossType;
	private static EntityType<Boss> newBarBossType;

	/** Set only while a test wants every box to fail as it hears of a change beside it. */
	static boolean failsWhenTold;
	/** Whether the boxes let nobody look at their items from outside. */
	static boolean showsNoItems;
	/** Whether the boxes write their items under the names of the game's own containers, at the top of their data. */
	static boolean writesLikeTheGame;

	private HistoryDoubles() {}

	static BlockState box(BoxFault fault) {
		return BOX_BLOCKS.get(fault).defaultBlockState();
	}

	static BlockEntityType<Box> boxType(BoxFault fault) {
		return BOXES.get(fault);
	}

	static EntityType<Creature> creature(CreatureFault fault) {
		return CREATURES.get(fault);
	}

	static EntityType<Boss> boss() {
		return bossType;
	}

	/** Makes its bar anew each time it reads its data. */
	static EntityType<Boss> newBarBoss() {
		return newBarBossType;
	}

	private static boolean enabled() {
		return Boolean.getBoolean("neoforge.gameTestServer")
				&& JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"));
	}

	private static ResourceLocation id(String kind, Enum<?> fault) {
		return ResourceLocation.fromNamespaceAndPath(NAMESPACE, kind + "_" + fault.name().toLowerCase(Locale.ROOT));
	}

	@SubscribeEvent
	public static void register(RegisterEvent event) {
		if (!enabled()) {
			return;
		}
		event.register(Registries.BLOCK, blocks -> {
			for (BoxFault fault : BoxFault.values()) {
				BOX_BLOCKS.put(fault, new BoxBlock(fault));
				blocks.register(id("box", fault), BOX_BLOCKS.get(fault));
			}
		});
		event.register(Registries.BLOCK_ENTITY_TYPE, types -> {
			for (BoxFault fault : BoxFault.values()) {
				BOXES.put(fault, BlockEntityType.Builder.of((pos, state) -> new Box(fault, pos, state), BOX_BLOCKS.get(fault))
						.build(null));
				types.register(id("box", fault), BOXES.get(fault));
			}
		});
		event.register(Registries.ENTITY_TYPE, types -> {
			for (CreatureFault fault : CreatureFault.values()) {
				EntityType.Builder<Creature> builder = EntityType.Builder.<Creature>of(
						(type, level) -> new Creature(fault, type, level), MobCategory.MISC).sized(0.6F, 0.6F);
				if (fault == CreatureFault.NEVER_SAVED) {
					builder.noSave();
				}
				CREATURES.put(fault, builder.build(id("creature", fault).toString()));
				types.register(id("creature", fault), CREATURES.get(fault));
			}
			ResourceLocation boss = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "boss");
			bossType = EntityType.Builder.<Boss>of((type, level) -> new Boss(false, type, level), MobCategory.MISC)
					.build(boss.toString());
			types.register(boss, bossType);
			ResourceLocation newBarBoss = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "boss_with_new_bar");
			newBarBossType = EntityType.Builder.<Boss>of((type, level) -> new Boss(true, type, level), MobCategory.MISC)
					.build(newBarBoss.toString());
			types.register(newBarBoss, newBarBossType);
		});
	}

	@SubscribeEvent
	public static void registerAttributes(EntityAttributeCreationEvent event) {
		CREATURES.values().forEach(type -> event.put(type, Mob.createMobAttributes().build()));
	}

	@SubscribeEvent
	public static void registerCapabilities(RegisterCapabilitiesEvent event) {
		for (BlockEntityType<Box> type : BOXES.values()) {
			event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type,
					(box, side) -> showsNoItems ? null : box.items);
			event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type, (box, side) -> box.tank);
			event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (box, side) -> box.energy);
		}
	}

	private static IllegalStateException fault(String what) {
		return new IllegalStateException("history double: " + what);
	}

	private static final class BoxBlock extends Block implements EntityBlock {
		private final BoxFault fault;

		BoxBlock(BoxFault fault) {
			super(BlockBehaviour.Properties.of().strength(0.5F));
			this.fault = fault;
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Box(fault, pos, state);
		}

		@Override
		protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moved) {
			if (failsWhenTold) {
				throw fault("this box fails as it hears of a change beside it");
			}
			super.neighborChanged(state, level, pos, block, from, moved);
		}

		// as a chest does
		@Override
		protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
			if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof Box box) {
				for (int slot = 0; slot < box.items.getSlots(); slot++) {
					Block.popResource(level, pos, box.items.getStackInSlot(slot).copy());
				}
			}
			super.onRemove(state, level, pos, newState, moved);
		}
	}

	static final class Box extends BlockEntity implements Clearable {
		private final BoxFault fault;
		final ItemStackHandler items = new ItemStackHandler(3);
		final FluidTank tank = new FluidTank(4000);
		final EnergyStorage energy = new EnergyStorage(1000);
		/** Nobody outside knows it. */
		int heat;
		/** The box beside it, as it found it when the game told it that it is loaded. */
		@Nullable Box partner;

		Box(BoxFault fault, BlockPos pos, BlockState state) {
			super(BOXES.get(fault), pos, state);
			this.fault = fault;
		}

		@Override
		public void onLoad() {
			super.onLoad();
			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (level.getBlockEntity(worldPosition.relative(side)) instanceof Box box) {
					partner = box;
				}
			}
		}

		@Override
		public void clearContent() {
			items.setSize(items.getSlots());
		}

		@Override
		protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			if (fault == BoxFault.SAVES_NOTHING) {
				throw fault("this box cannot be saved");
			}
			super.saveAdditional(tag, registries);
			tag.putInt("heat", heat);
			if (fault == BoxFault.SAVING_THROWS) {
				throw fault("this box can be saved only in part");
			}
			if (writesLikeTheGame) {
				tag.merge(items.serializeNBT(registries));
			}
			else {
				tag.put("items", items.serializeNBT(registries));
			}
			tag.put("fluid", tank.writeToNBT(registries, new CompoundTag()));
			tag.put("energy", energy.serializeNBT(registries));
		}

		@Override
		protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			if (fault == BoxFault.LOADING_THROWS && tag.contains("items")) {
				throw fault("this box cannot be read");
			}
			if (fault == BoxFault.NEEDS_LEVEL) {
				Objects.requireNonNull(level, "history double: this box needs its level");
			}
			super.loadAdditional(tag, registries);
			heat = tag.getInt("heat");
			if (fault != BoxFault.FORGETS_CONTENTS && (tag.contains("items") || tag.contains("Items"))) {
				items.deserializeNBT(registries, tag.contains("Items") ? tag : tag.getCompound("items"));
				tank.readFromNBT(registries, tag.getCompound("fluid"));
				energy.deserializeNBT(registries, Objects.requireNonNull(tag.get("energy")));
			}
		}
	}

	/** Never asks whether its box still stands there. */
	static final class BoxMenu extends AbstractContainerMenu {
		final Box box;

		BoxMenu(Box box) {
			super(null, 1);
			this.box = box;
		}

		@Override
		public ItemStack quickMoveStack(Player player, int slot) {
			return ItemStack.EMPTY;
		}

		@Override
		public boolean stillValid(Player player) {
			return true;
		}
	}

	static final class Creature extends PathfinderMob {
		private final CreatureFault fault;
		/** Nobody outside knows it. */
		int mood;

		Creature(CreatureFault fault, EntityType<Creature> type, Level level) {
			super(type, level);
			this.fault = fault;
		}

		@Override
		public void addAdditionalSaveData(CompoundTag tag) {
			if (fault == CreatureFault.SAVING_THROWS) {
				throw fault("this creature cannot be saved");
			}
			super.addAdditionalSaveData(tag);
			tag.putInt("Mood", mood);
		}

		@Override
		public void readAdditionalSaveData(CompoundTag tag) {
			if (fault == CreatureFault.LOADING_THROWS && tag.contains("Mood")) {
				throw fault("this creature cannot be read");
			}
			super.readAdditionalSaveData(tag);
			if (fault != CreatureFault.FORGETS_MOOD) {
				mood = tag.getInt("Mood");
			}
		}
	}

	/**
	 * Comes back whole from its data. While it reads that, it puts the player next to it on its bar, or makes a new bar with
	 * nobody on it.
	 */
	static final class Boss extends Entity {
		/** Each one that has read its data and kept its bar, in that order. */
		static final List<Boss> READ = new ArrayList<>();
		/** Set only while a test wants it to fail as a player stops seeing it. */
		static boolean failsToLetGo;

		private final boolean makesNewBar;
		ServerBossEvent bar = newBar();
		/** How often it was told that a player starts or stops seeing it. */
		int toldOfWatchers;

		Boss(boolean makesNewBar, EntityType<Boss> type, Level level) {
			super(type, level);
			this.makesNewBar = makesNewBar;
		}

		private static ServerBossEvent newBar() {
			return new ServerBossEvent(Component.literal("history double"), BossEvent.BossBarColor.WHITE,
					BossEvent.BossBarOverlay.PROGRESS);
		}

		@Override
		protected void readAdditionalSaveData(CompoundTag tag) {
			if (makesNewBar) {
				bar = newBar();
				return;
			}
			READ.add(this);
			if (level().getNearestPlayer(this, 64.0) instanceof ServerPlayer player) {
				bar.addPlayer(player);
			}
		}

		@Override
		public void startSeenByPlayer(ServerPlayer player) {
			toldOfWatchers++;
			bar.addPlayer(player);
		}

		@Override
		public void stopSeenByPlayer(ServerPlayer player) {
			toldOfWatchers++;
			if (failsToLetGo) {
				throw fault("this boss fails as a player stops seeing it");
			}
			bar.removePlayer(player);
		}

		@Override
		protected void addAdditionalSaveData(CompoundTag tag) {}

		@Override
		protected void defineSynchedData(SynchedEntityData.Builder data) {}
	}
}
