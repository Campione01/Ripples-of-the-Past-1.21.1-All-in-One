package rotp.core.mechanics.standdisc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter;
import rotp.core.subsystems.StoryPart;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.util.functions.ItemUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class StandDiscItem extends Item {

	public StandDiscItem(Properties properties) {
		super(properties);
		// 1.16: a dispenser inserts the disc into the entity in front of it
		DispenserBlock.registerBehavior(this, new DefaultDispenseItemBehavior() {
			@Override
			protected ItemStack execute(BlockSource blockSource, ItemStack stack) {
				Direction direction = blockSource.state().getValue(DispenserBlock.FACING);
				BlockPos targetPos = blockSource.pos().relative(direction);
				List<LivingEntity> targets = blockSource.level().getEntitiesOfClass(
						LivingEntity.class, new AABB(targetPos), EntitySelector.NO_SPECTATORS);
				for (LivingEntity target : targets) {
					if (giveStandFromDisc(target, stack)) {
						stack.shrink(1);
						return stack;
					}
				}
				return super.execute(blockSource, stack);
			}
		});
	}

	// 1.16 giveStandFromDisc: only an entity that can hold a Stand and has none gets it
	public static boolean giveStandFromDisc(LivingEntity target, ItemStack discItem) {
		if (target.level().isClientSide()) return false;
		StandWrittenOnDisc discStand = discItem.get(ModItemDataComponents.DISC_STAND.get());
		if (discStand == null || !discStand.isValid()) return false;
		if (StandUtil.isStandBanned(discStand.getInstance().getStandType(), false)) return false;
		if (target instanceof Player) {
			PowerClass.STAND.attachPower(target);
		}
		StandPower stand = PowerClass.STAND.get(target);
		if (stand == null || stand.getStandInstance().isPresent()) return false;
		StandPowerTransitions.TransitionContext context =
				new StandPowerTransitions.TransitionContext(ModItems.STAND_DISC.getId(), null);
		if (!StandPowerTransitions.insert(stand, discStand.copyStandInstance(), context).applied()) {
			return false;
		}
		// the caller uses the disc up
		takePutOut(target, discItem);
		return true;
	}

	@Override
	public void appendHoverText(ItemStack item, Item.TooltipContext ctx, List<Component> tooltip, TooltipFlag flags) {
		StandWrittenOnDisc discStand = item.get(ModItemDataComponents.DISC_STAND.get());
		if (discStand == null || !discStand.isValid()) return;
		
		StandInstance standInstance = discStand.getInstance();
		StandType standType = standInstance.getStandType();
		Component standName = standInstance.getStandName(true);
		if (standName != null) {
			tooltip.add(standName);
		}

		StandSkin skin = StandSkinsLoader.getInstance().getSkin(standInstance);
		if (skin != null) {
			Holder<StoryPart> storyPart = skin.getStoryPart(ctx.registries());
			if (storyPart != null) {
				tooltip.add(storyPart.value().getPartName());
			}
		}

		for (StandPart standPart : StandPart.values()) {
			if (!standInstance.hasPart(standPart)) {
				tooltip.add(Component.translatable("jojo.disc.missing_part." + standPart.serializedName())
						.withStyle(ChatFormatting.DARK_GRAY));
			}
		}
		
		if (standType != null && !standType.discExtraTooltip.isEmpty()) {
			tooltip.add(CommonComponents.EMPTY);
			tooltip.addAll(standType.discExtraTooltip);
		}
	}
	
	@Nullable
	public String getCreatorModId(ItemStack itemStack) {
		ResourceLocation id;
		StandInstance stand = getStandInstance(itemStack);
		if (stand != null) {
			id = stand.getStandId();
			if (id != null) {
				return id.getNamespace();
			}
		}
		return super.getCreatorModId(itemStack);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack discItem = player.getItemInHand(hand);
		if (!level.isClientSide()) {
			// hands that only pose as a player are gone after the click, and the Stand would be with them
			if (player instanceof EntityAsPlayerWrapper) {
				return refuse(player, discItem, Component.translatable("jojo.disc.cannot_use"));
			}
			StandWrittenOnDisc discStand = discItem.get(ModItemDataComponents.DISC_STAND.get());
			if (discStand == null || !discStand.isValid()) {
				return refuse(player, discItem, Component.translatable("jojo.disc.empty"));
			}
			StandInstance replacement = discStand.copyStandInstance();
			// 1.16: a banned Stand's disc can't be used
			if (StandUtil.isStandBanned(replacement.getStandType(), false)) {
				return refuse(player, discItem,
						Component.translatable("jojo.disc.banned", replacement.getStandName(false)));
			}

			PowerClass.STAND.attachPower(player);
			StandPower stand = PowerClass.STAND.get(player);
			if (stand != null) {
				// Ask before the mutation veto, which would send the same holder notice itself.
				if (player instanceof ServerPlayer serverPlayer
						&& stand.temporaryLoanId() == null && replacement.standExists()) {
					var held = StandUniquenessApi.refusal(serverPlayer, replacement.getStandId());
					if (held.isPresent()) {
						return refuse(player, discItem, held.get());
					}
				}
				StandPowerTransitions.TransitionContext context =
						new StandPowerTransitions.TransitionContext(
								ModItems.STAND_DISC.getId(),
								player);
				StandPowerTransitions.Result transition = stand.getStandInstance()
						.map(current -> StandPowerTransitions.replace(
								stand,
								current.getStandId(),
								replacement,
								context))
						.orElseGet(() -> StandPowerTransitions.insert(
								stand, replacement, context));
				if (!transition.applied()) {
					String reason = switch (transition.status()) {
						case INVALID_REPLACEMENT -> replacement.standExists()
								? "jojo.disc.duplicate" : "jojo.disc.unavailable";
						case VETOED -> stand.temporaryLoanId() != null ? "jojo.disc.loan"
								: stand.hasPower() ? "jojo.disc.protected" : "jojo.disc.unavailable";
						case STAND_ALREADY_PRESENT, NO_STAND, SOURCE_MISMATCH -> "jojo.disc.changed";
						default -> "jojo.disc.cannot_use";
					};
					return refuse(player, discItem, Component.translatable(reason));
				}
				takePutOut(player, discItem);
				// Creative keeps an unmarked copy and makes no replacement disc.
				if (!player.getAbilities().instabuild) {
					discItem.shrink(1);
					transition.previous().filter(StandInstance::standExists).ifPresent(prev -> {
						ItemStack previousDisc = withStand(prev);
						markPutOut(player, previousDisc);
						ItemEntity discItemEntity = toss(player, previousDisc);
						if (discItemEntity != null) {
							discItemEntity.setPickUpDelay(5);
							discItemEntity.setTarget(player.getUUID());
						}
						else if (!previousDisc.isEmpty()) {
							// A refused toss: the old Stand's disc takes the used disc's place.
							if (discItem.isEmpty()) {
								player.setItemInHand(hand, previousDisc);
							}
							else {
								keep(player, previousDisc);
							}
						}
					});
				}
			}
			else {
				return refuse(player, discItem, Component.translatable("jojo.disc.cannot_use"));
			}
			// The hand's current stack: the caller empties the hand when the returned one is empty.
			return InteractionResultHolder.success(player.getItemInHand(hand));
		}
		return InteractionResultHolder.consume(discItem);
	}

	private static InteractionResultHolder<ItemStack> refuse(Player player, ItemStack disc, Component reason) {
		player.displayClientMessage(reason, true);
		return InteractionResultHolder.fail(disc);
	}

	@Nullable
	public static StandInstance getStandInstance(ItemStack discItem) {
		StandWrittenOnDisc discStand = discItem.get(ModItemDataComponents.DISC_STAND.get());
		if (discStand == null || !discStand.isValid()) return null;

		return discStand.copyStandInstance();
	}

	/** The id of the Stand on the disc, also of one no longer in the game; null for a disc with none. */
	@Nullable
	public static ResourceLocation getStandId(ItemStack discItem) {
		StandInstance stand = getStandInstance(discItem);
		return stand != null ? stand.getStandId() : null;
	}

	public static ItemStack withStand(StandInstance standInstance) {
		ItemStack disc = new ItemStack(ModItems.STAND_DISC.get());
		disc.set(ModItemDataComponents.DISC_STAND.get(), new StandWrittenOnDisc(standInstance));
		return disc;
	}

	// Only discs extracted from an existing holder get an identity.
	public static final String PUT_OUT_TAG = "WSPutOut";

	/** Null when the disc could not be tossed and went into the dropper's inventory instead. */
	@Nullable
	public static ItemEntity dropPutOut(LivingEntity previousUser, Player dropper, StandInstance stand) {
		ItemStack disc = withStand(stand);
		markPutOut(previousUser, disc);
		ItemEntity dropped = toss(dropper, disc);
		if (dropped != null) {
			// Left to the dropper: a dummy that takes the new disc stands where the old one lands.
			dropped.setPickUpDelay(5);
			dropped.setTarget(dropper.getUUID());
		}
		else if (!disc.isEmpty()) {
			keep(dropper, disc);
		}
		return dropped;
	}

	// Null when a mod cancelled the toss or refused the item entity; the disc is then still to be placed.
	@Nullable
	private static ItemEntity toss(Player dropper, ItemStack disc) {
		ItemEntity dropped = dropper.drop(disc, false);
		return dropped != null && dropped.isAddedToLevel() ? dropped : null;
	}

	// The Stand on the disc must not be lost: the inventory if it has room, else the ground without the toss.
	private static void keep(Player player, ItemStack disc) {
		if (player.getInventory().getFreeSlot() >= 0 && player.getInventory().add(disc) && disc.isEmpty()) {
			return;
		}
		if (!player.level().addFreshEntity(ItemUtil.dropAt(player, disc))) {
			JojoMod.getLogger().error("Could not place the Stand disc {} of {}", disc, player.getScoreboardName());
		}
	}

	public static void markPutOut(LivingEntity previousUser, ItemStack disc) {
		MinecraftServer server = previousUser.getServer();
		StandInstance stand = getStandInstance(disc);
		if (server == null || stand == null || stand.getStandId() == null || isPutOut(disc)) {
			return;
		}
		UUID discId = UUID.randomUUID();
		CustomData.update(DataComponents.CUSTOM_DATA, disc, tag -> tag.putUUID(PUT_OUT_TAG, discId));
		ServerDuplicateCounter.StandHolders.get(server).putOnDisc(discId, stand.getStandId());
		if (previousUser.isDeadOrDying() && !(previousUser instanceof Player)) {
			DISC_OF_DEATH.put(previousUser, discId);
		}
		HistoryRuntime history = HistoryRuntime.of(server);
		if (history != null) {
			history.items.putOnDisc(previousUser, disc);
		}
	}

	/** By a dead creature, the disc its death has left. By identity, as weak keys are: an id is given again. */
	private static final Map<LivingEntity, UUID> DISC_OF_DEATH = new MapMaker().weakKeys().makeMap();
	/** A disc drops at the feet of the dead, and lies there for as long as the body does. */
	private static final double DISC_OF_DEATH_BLOCKS = 16.0;

	/**
	 * Server: a dead creature keeps its Stand after all, so the disc of its death goes from the ground.
	 *
	 * @return whether there is no such disc any more; false if somebody or something has taken it
	 */
	public static boolean takeBackFromGround(LivingEntity dead) {
		UUID disc = dead.isDeadOrDying() ? DISC_OF_DEATH.remove(dead) : null;
		if (disc == null || !ServerDuplicateCounter.StandHolders.get(dead.getServer()).isOnRecord(disc)) {
			return true;
		}
		List<ItemEntity> lying = dead.level().getEntitiesOfClass(ItemEntity.class,
				dead.getBoundingBox().inflate(DISC_OF_DEATH_BLOCKS), item -> disc.equals(discId(item.getItem())));
		for (ItemEntity item : lying) {
			takePutOut(dead, item.getItem());
			item.discard();
		}
		return !lying.isEmpty();
	}

	public static boolean isPutOut(ItemStack disc) {
		return isPutOut(disc.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
	}

	/** @param customData what an item carries as {@link DataComponents#CUSTOM_DATA}, as saved */
	public static boolean isPutOut(CompoundTag customData) {
		return customData.hasUUID(PUT_OUT_TAG) || isLegacyPutOut(customData);
	}

	// r774 marked a disc with a boolean and counted its Stand without a record of the disc
	private static boolean isLegacyPutOut(CompoundTag data) {
		return data.getTagType(PUT_OUT_TAG) == Tag.TAG_BYTE && data.getBoolean(PUT_OUT_TAG);
	}

	public static void takePutOut(LivingEntity newUser, ItemStack disc) {
		retireDisc(newUser.getServer(), disc);
	}

	// Vanilla can move a remainder to another slot or empty it into an inventory before consuming its disc.
	public static Consumer<ItemStack> craftingConsumption(@Nullable MinecraftServer server, List<ItemStack> remainders) {
		if (server == null) return ignored -> {};
		List<UUID> kept = null;
		for (ItemStack stack : remainders) {
			UUID id = discId(stack);
			if (id != null) {
				if (kept == null) kept = new java.util.ArrayList<>();
				kept.add(id);
			}
		}
		List<UUID> returned = kept == null ? List.of() : kept;
		return removed -> {
			UUID id = discId(removed);
			if (id != null && !returned.contains(id)) retireDisc(server, removed);
		};
	}

	/** {@link #discId(CompoundTag)} of a stack. */
	@Nullable
	public static UUID discId(ItemStack stack) {
		if (!(stack.getItem() instanceof StandDiscItem)) return null;
		return discId(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
	}

	/**
	 * The id under which {@link ServerDuplicateCounter.StandHolders} has a disc with the Stand of somebody it was taken
	 * from; null for any other item, and for a disc from before they had ids.
	 *
	 * @param customData what an item carries as {@link DataComponents#CUSTOM_DATA}, as saved
	 */
	@Nullable
	public static UUID discId(CompoundTag customData) {
		return customData.hasUUID(PUT_OUT_TAG) ? customData.getUUID(PUT_OUT_TAG) : null;
	}

	private static void retireDisc(@Nullable MinecraftServer server, ItemStack disc) {
		if (server == null) return;
		CompoundTag data = disc.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		boolean legacy = isLegacyPutOut(data);
		if (!data.hasUUID(PUT_OUT_TAG) && !legacy) return;
		StandInstance stand = getStandInstance(disc);
		if (stand == null) return;
		ServerDuplicateCounter.StandHolders holders = ServerDuplicateCounter.StandHolders.get(server);
		if (legacy) {
			holders.takeUnidentifiedFromDisc(stand.getStandId());
		}
		else {
			holders.takeFromDisc(data.getUUID(PUT_OUT_TAG), stand.getStandId());
		}
		CustomData.update(DataComponents.CUSTOM_DATA, disc, tag -> tag.remove(PUT_OUT_TAG));
	}

	@Override
	public void onDestroyed(ItemEntity item, DamageSource damage) {
		retireDisc(item.getServer(), item.getItem());
	}

	@SubscribeEvent
	public static void onDiscLeftLevel(EntityLeaveLevelEvent event) {
		if (!(event.getEntity() instanceof ItemEntity item) || item.level().isClientSide()) return;
		// Pickup and container transfers also discard the entity. Check expiry after any lifespan extension.
		Entity.RemovalReason reason = item.getRemovalReason();
		if (reason == Entity.RemovalReason.KILLED || reason == Entity.RemovalReason.DISCARDED
				&& (item.getAge() >= item.lifespan || item.getY() < item.level().getMinBuildHeight() - 64)) {
			retireDiscsIn(item.getServer(), item.getItem());
		}
	}

	// A shulker box or a bundle takes its discs with it; one destroyed by damage spills them first.
	private static void retireDiscsIn(@Nullable MinecraftServer server, ItemStack stack) {
		if (stack.getItem() instanceof StandDiscItem) {
			retireDisc(server, stack);
			return;
		}
		ItemContainerContents container = stack.get(DataComponents.CONTAINER);
		if (container != null) {
			for (ItemStack inner : container.nonEmptyItemsCopy()) retireDiscsIn(server, inner);
		}
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null) {
			for (ItemStack inner : bundle.itemsCopy()) retireDiscsIn(server, inner);
		}
	}

}
