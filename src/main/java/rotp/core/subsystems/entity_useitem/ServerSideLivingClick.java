package rotp.core.subsystems.entity_useitem;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LeadItem;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.util.functions.AttributeUtil;
import rotp.core.compat.v1_21_4.missingmethods._ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public class ServerSideLivingClick {
	/** Mods that add slots for worn things: an item fits into one of theirs by a tag in this namespace. */
	private static final Set<String> WORN_THINGS_NAMESPACES = Set.of("accessories", "curios", "trinkets");
	
	public static boolean rightClick(LivingEntity entity, @Nullable ServerPlayer actualPlayer, 
			HitResult hitResult, InteractionHand... hands) {
		Level level = entity.level(); if (level.isClientSide()) return false;
		
		ServerPlayerLivingWrapper entityWrapper = ServerPlayerLivingWrapper.create(entity, actualPlayer);
		if (actualPlayer != null) {
			actualPlayer.resetLastActionTime();
		}
		for (InteractionHand hand : orderedDistinctHands(hands)) {
			// A locked hand still gets its empty-hand interaction, including opening doors.
			ItemStack item = entityWrapper.getItemInHand(hand);
			if (!item.isItemEnabled(level.enabledFeatures())) {
				continue;
			}

			// A main hand that cannot reach this block must not veto placement by the off hand; at the user's side it never does (outOfReach).
			if (hand == InteractionHand.MAIN_HAND && entity instanceof StandEntity && actualPlayer != null && entityWrapper.whoAims() == entityWrapper
					&& !(item.getItem() instanceof BlockItem) && entityWrapper.getOffhandItem().getItem() instanceof BlockItem
					&& hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
					&& !canInteractWithBlock(entity, block.getBlockPos(), 1.0)) {
				continue;
			}

			InteractionResult result = null;
			if (hitResult != null) {
				result = _interactWithTarget(entity, entityWrapper, actualPlayer, item, hand, hitResult);
			}
			if (isTerminalTargetFailure(hitResult, result)) {
				entityWrapper.checkInventoryChanges();
				return false;
			}

			if (shouldUseItemWithoutTarget(result) && !item.isEmpty()) {
				result = _useItemNoTarget(entity, entityWrapper, item, hand);
			}

			if (result != null && (result.shouldSwing() || isStandUseAtOnce(entity, result))) {
//			if (success.swingSource() == InteractionResult.SwingSource.SERVER) {
				entity.swing(hand, true);
			}
			entityWrapper.checkInventoryChanges();
			if (!shouldTryNextHand(result)) {
				if (entity instanceof StandEntity stand) stand.syncHandItems();
				return true;
			}
		}
		return false;
	}

	/**
	 * What vanilla does at once (a placed block, a poured bucket) answers CONSUME on the server and leaves the swing to the player's
	 * client, which a Stand has not; so does the beginning of a use over time, which shows a clip of its own.
	 */
	private static boolean isStandUseAtOnce(LivingEntity entity, InteractionResult result) {
		return result == InteractionResult.CONSUME && entity instanceof StandEntity && !entity.isUsingItem();
	}

	/**
	 * For a target farther than the body reaches. A Stand at its user's side, whose own hand would reach it, leaves the target alone
	 * and uses what it holds by itself, as a player who points at nothing; otherwise the click ends.
	 */
	private static InteractionResult outOfReach(ServerPlayerLivingWrapper hands, HitResult target) {
		ServerPlayer aiming = hands.whoAims();
		double userReachBlocks = target instanceof EntityHitResult ? aiming.entityInteractionRange() : aiming.blockInteractionRange();
		return aiming != hands && isWithinReach(aiming, target, userReachBlocks) ? InteractionResult.PASS : InteractionResult.FAIL;
	}

	private static boolean isWithinReach(LivingEntity aiming, HitResult target, double reachBlocks) {
		return target.getLocation().closerThan(aiming.getEyePosition(), reachBlocks);
	}

	@ApiStatus.Internal
	static boolean shouldTryNextHand(@Nullable InteractionResult result) {
		return result == null || !result.consumesAction();
	}

	@ApiStatus.Internal
	static boolean shouldUseItemWithoutTarget(@Nullable InteractionResult result) {
		return result == null || result == InteractionResult.PASS;
	}

	@ApiStatus.Internal
	static boolean isTerminalTargetFailure(
			@Nullable HitResult target,
			@Nullable InteractionResult result) {
		return target != null && result == InteractionResult.FAIL;
	}

	@ApiStatus.Internal
	static List<InteractionHand> orderedDistinctHands(InteractionHand... hands) {
		if (hands == null || hands.length == 0) {
			hands = InteractionHand.values();
		}
		List<InteractionHand> orderedHands = new ArrayList<>(hands.length);
		EnumSet<InteractionHand> seenHands = EnumSet.noneOf(InteractionHand.class);
		for (InteractionHand hand : hands) {
			if (hand != null && seenHands.add(hand)) {
				orderedHands.add(hand);
			}
		}
		return orderedHands;
	}

	public static InteractionResult _interactWithTarget(LivingEntity entity, ServerPlayerLivingWrapper entityWrapper,
			@Nullable ServerPlayer actualPlayer, ItemStack item, InteractionHand hand, HitResult hitResult) {
		Level level = entity.level();
		ItemStack originalItemCopy = item.copy();

		return switch (hitResult.getType()) {
			case ENTITY -> {
				EntityHitResult entityHitResult = (EntityHitResult) hitResult;
				Entity targetEntity = entityHitResult.getEntity();
	
				if (!level.getWorldBorder().isWithinBounds(targetEntity.blockPosition())) {
					yield InteractionResult.FAIL;
				}
	
				if (!canInteractWithEntity(entity, targetEntity, 3.0)) {
					yield outOfReach(entityWrapper, entityHitResult);
				}

				// with no player behind the hands it would be tamed for nobody, and its food would be gone
				if (actualPlayer == null && targetEntity instanceof OwnableEntity wild && wild.getOwnerUUID() == null) {
					yield InteractionResult.PASS;
				}
	
	
				BlockPos around = targetEntity.blockPosition();
				passLeads(entity, entityWrapper, around);
				Vec3 localHitPos = entityHitResult.getLocation().subtract(targetEntity.getX(), targetEntity.getY(), targetEntity.getZ());
				InteractionResult interactionResult = CommonHooks.onInteractEntityAt(entityWrapper, targetEntity, localHitPos, hand);
				if (interactionResult == null) {
					interactionResult = touch(entityWrapper, targetEntity,
							() -> targetEntity.interactAt(entityWrapper, localHitPos, hand));
				}
	
				if (actualPlayer != null && /*interactionResult instanceof InteractionResult.Success success*/interactionResult.consumesAction()) {
					CriteriaTriggers.PLAYER_INTERACTED_WITH_ENTITY.trigger(actualPlayer, 
							/*success.wasItemInteraction()*/ interactionResult.indicateItemUse() ? originalItemCopy : ItemStack.EMPTY, targetEntity);
				}
	
	
				if (!interactionResult.consumesAction()) {
					interactionResult = null;
					interactionResult = CommonHooks.onInteractEntity(entityWrapper, targetEntity, hand);
					if (interactionResult == null) {
						interactionResult = touch(entityWrapper, targetEntity, () -> targetEntity.interact(entityWrapper, hand));
						
						if (interactionResult.consumesAction()) {
							if (item.isEmpty()) {
								EventHooks.onPlayerDestroyItem(entityWrapper, originalItemCopy, hand);
							}
						}
						else {
							if (!item.isEmpty() && targetEntity instanceof LivingEntity targetLiving) {
								interactionResult = touch(entityWrapper, targetEntity,
										() -> item.interactLivingEntity(entityWrapper, targetLiving, hand));
								if (interactionResult.consumesAction()) {
									level.gameEvent(GameEvent.ENTITY_INTERACT, targetEntity.position(), GameEvent.Context.of(entityWrapper));
									if (item.isEmpty()) {
										EventHooks.onPlayerDestroyItem(entityWrapper, originalItemCopy, hand);
										entity.setItemInHand(hand, ItemStack.EMPTY);
									}
								}
							}
						}
					}
					if (!interactionResult.consumesAction()) {
						interactionResult = InteractionResult.PASS;
					}
	
					if (actualPlayer != null && /*interactionResult instanceof InteractionResult.Success success*/interactionResult.consumesAction()) {
						CriteriaTriggers.PLAYER_INTERACTED_WITH_ENTITY.trigger(actualPlayer, 
								/*success.wasItemInteraction()*/ interactionResult.indicateItemUse() ? originalItemCopy : ItemStack.EMPTY, targetEntity);
					}
				}
	
				passLeads(entityWrapper, entity, around);
				yield interactionResult;
			}
			case BLOCK -> {
				BlockHitResult blockHitResult = (BlockHitResult) hitResult;
				BlockPos blockPos = blockHitResult.getBlockPos();
				if (!level.getWorldBorder().isWithinBounds(blockPos) || !level.mayInteract(entityWrapper, blockPos)) {
					yield InteractionResult.FAIL;
				}
	
				if (entity instanceof StandEntity stand && actualPlayer != null && item.getItem() instanceof BlockItem) {
					// Match the crosshair pick, with the player's reach modifiers, at the clicked face.
					LivingEntity looker = ActionTargetRange.standLooker(stand, actualPlayer);
					if (!isWithinReach(looker, blockHitResult, actualPlayer.blockInteractionRange())) {
						yield InteractionResult.FAIL;
					}
				}
				else if (!canInteractWithBlock(entity, blockPos, 1.0)) {
					yield outOfReach(entityWrapper, blockHitResult);
				}
	
				Vec3 localHitPos = blockHitResult.getLocation().subtract(Vec3.atCenterOf(blockPos));
				double d0 = 1.0000001;
				if (Math.abs(localHitPos.x()) >= d0 || Math.abs(localHitPos.y()) >= d0 || Math.abs(localHitPos.z()) >= d0) {
					yield InteractionResult.FAIL;
				}
	
				int maxBuildHeight = entity.level().getMaxBuildHeight() - 1;
//				int maxBuildHeight = entity.level().getMaxY();
				if (blockPos.getY() > maxBuildHeight) {
					if (actualPlayer != null) {
						actualPlayer.sendSystemMessage(Component.translatable("build.tooHigh", maxBuildHeight)
								.withStyle(ChatFormatting.RED), true);
					}
					yield InteractionResult.FAIL;
				}
	
	
				passLeads(entity, entityWrapper, blockPos);
				InteractionResult interactionResult = _useItemOnBlock(entity, entityWrapper, actualPlayer, level, item, hand, blockHitResult);
				passLeads(entityWrapper, entity, blockPos);
				if (actualPlayer != null && interactionResult.consumesAction()) {
					CriteriaTriggers.ANY_BLOCK_USE.trigger(actualPlayer, blockHitResult.getBlockPos(), item.copy());
				}

				ItemCooldowns cooldowns = entityWrapper.getCooldowns();
				if (actualPlayer != null
						&& blockHitResult.getDirection() == Direction.UP
						&& !interactionResult.consumesAction()
						&& blockPos.getY() >= maxBuildHeight
						&& /* wasBlockPlacementAttempt */ !item.isEmpty() && (item.getItem() instanceof BlockItem || item.getItem() instanceof BucketItem) && (cooldowns == null || !_ItemStack.isOnCooldown(item, cooldowns))) {
					actualPlayer.sendSystemMessage(Component.translatable("build.tooHigh", maxBuildHeight)
							.withStyle(ChatFormatting.RED), true);
				}
	
				yield interactionResult; 
			}
			default -> InteractionResult.PASS;
		};
	}

	/** What lives keeps in mind who touched it; other things may take hold of the body, and find it by its id. */
	private static InteractionResult touch(ServerPlayerLivingWrapper hands, Entity target, Supplier<InteractionResult> touch) {
		return target instanceof LivingEntity ? hands.inThePlayersName(touch) : touch.get();
	}

	/**
	 * The body holds its leads, for the wrapper stays where it was made; but an animal, a fence and the knot on it ask for those
	 * of the player who touches them. Nobody else needs to hear of it: both have the same id.
	 */
	private static void passLeads(Entity from, Entity to, BlockPos around) {
		for (Leashable led : LeadItem.leashableInArea(to.level(), around, animal -> animal.getLeashHolder() == from)) {
			led.setLeashedTo(to, false);
		}
	}

	public static InteractionResult _useItemOnBlock(LivingEntity entity, ServerPlayerLivingWrapper entityWrapper,
			@Nullable ServerPlayer actualPlayer, Level level, ItemStack item, InteractionHand hand, BlockHitResult targetBlock) {
		BlockPos blockPos = targetBlock.getBlockPos();
		BlockState blockState = level.getBlockState(blockPos);
		if (!blockState.getBlock().isEnabled(level.enabledFeatures())) {
			return InteractionResult.FAIL;
		}
		PlayerInteractEvent.RightClickBlock event = CommonHooks.onRightClickBlock(entityWrapper, hand, blockPos, targetBlock);
		if (event.isCanceled()) {
			return event.getCancellationResult();
		}
		
		UseOnContext context = new UseOnContext(entityWrapper, hand, targetBlock);
		if (event.getUseItem() != TriState.FALSE) {
			InteractionResult result = item.onItemUseFirst(context);
			if (result != InteractionResult.PASS) return result;
		}
		boolean hasAnItem = !entityWrapper.getMainHandItem().isEmpty() || !entityWrapper.getOffhandItem().isEmpty();
		boolean shift = (entityWrapper.isSecondaryUseActive() && hasAnItem) && !(
				entityWrapper.getMainHandItem().doesSneakBypassUse(level, blockPos, entityWrapper)
				&& entityWrapper.getOffhandItem().doesSneakBypassUse(level, blockPos, entityWrapper));
		ItemStack originalItemCopy = item.copy();
		// Only placement inherits the player reach. Opening a block still uses the Stand reach.
		boolean inBlockReach = !(entity instanceof StandEntity && actualPlayer != null && item.getItem() instanceof BlockItem)
				|| canInteractWithBlock(entity, blockPos, 1.0);
		if (inBlockReach && (event.getUseBlock().isTrue() || event.getUseBlock().isDefault() && !shift)) {
			ItemInteractionResult _itemInteractionResult = entityWrapper.inThePlayersName(
					() -> blockState.useItemOn(item, level, entityWrapper, hand, targetBlock));
			InteractionResult interactionResult = _itemInteractionResult.result();
			if (interactionResult.consumesAction()) {
				if (actualPlayer != null) {
					CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(actualPlayer, blockPos, originalItemCopy);
				}
				return interactionResult;
			}

			if (_itemInteractionResult == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && hand == InteractionHand.MAIN_HAND) {
				interactionResult = blockState.useWithoutItem(level, entityWrapper, targetBlock);
				if (interactionResult.consumesAction()) {
					if (actualPlayer != null) {
						CriteriaTriggers.DEFAULT_BLOCK_USE.trigger(actualPlayer, blockPos);
					}
					return interactionResult;
				}
			}
		}

		ItemCooldowns cooldowns = entityWrapper.getCooldowns();
		if (event.getUseItem().isTrue() || (!item.isEmpty() && (cooldowns == null || !_ItemStack.isOnCooldown(item, cooldowns)))) {
			if (event.getUseItem().isFalse()) return InteractionResult.PASS;
			InteractionResult interactionResult = item.useOn(context);

			if (interactionResult.consumesAction() && actualPlayer != null) {
				CriteriaTriggers.ITEM_USED_ON_BLOCK.trigger(actualPlayer, blockPos, originalItemCopy);
			}

			return interactionResult;
		} else {
			return InteractionResult.PASS;
		}
	}

	public static InteractionResult _useItemNoTarget(LivingEntity entity, Player entityWrapper, ItemStack item, InteractionHand hand) {
		ItemCooldowns cooldowns = entityWrapper.getCooldowns();
		if (cooldowns != null && _ItemStack.isOnCooldown(item, cooldowns)) {
			return InteractionResult.PASS;
		} else {
			ItemStack before = item.copy();
			InteractionResult interactionResult = CommonHooks.onItemRightClick(entityWrapper, hand);
			if (isWornThing(before)) {
				boolean done = interactionResult != null && interactionResult.consumesAction();
				ItemStack left = entityWrapper.getItemInHand(hand);
				if (done || !left.is(before.getItem()) || left.getCount() < before.getCount()) {
					// those mods put it on whoever right-clicks with it, and what the wrapper wears is gone with the wrapper
					entity.setItemInHand(hand, before);
					item = before;
				}
				if (done) {
					interactionResult = null;
				}
			}
			if (interactionResult != null) {
				return interactionResult;
			}

			Level level = entity.level();
			int itemCount = item.getCount();
			int damage = item.getDamageValue();
			if (entity instanceof StandEntity stand) stand.setUsedItemHand(hand);
//			interactionResult = item.use(level, entityWrapper, hand);
			InteractionResultHolder<ItemStack> _holder = item.use(level, entityWrapper, hand);
			interactionResult = _holder.getResult();

			ItemStack resultItem = null;
			resultItem = _holder.getObject();
//			if (interactionResult instanceof InteractionResult.Success success) {
//				resultItem = success.heldItemTransformedTo();
//			}
//			if (resultItem == null) {
//				resultItem = entity.getItemInHand(hand);
//			}

			if ((
					resultItem == item
					&& resultItem.getCount() == itemCount
					&& resultItem.getUseDuration(entity) <= 0
					&& resultItem.getDamageValue() == damage)
						|| (
					// interactionResult instanceof InteractionResult.Fail
					interactionResult == InteractionResult.FAIL
					&& resultItem.getUseDuration(entity) > 0
					&& !entity.isUsingItem())) {
				return interactionResult;
			} else {
				if (item != resultItem) {
					entity.setItemInHand(hand, resultItem);
				}
				if (resultItem.isEmpty()) {
					entity.setItemInHand(hand, ItemStack.EMPTY);
				}

				return interactionResult;
			}
		}
	}
	
	private static boolean isWornThing(ItemStack item) {
		return item.getTags().anyMatch(tag -> WORN_THINGS_NAMESPACES.contains(tag.location().getNamespace()));
	}

	public static boolean canInteractWithEntity(LivingEntity entity, Entity target, double distance) {
		if (target.isRemoved()) return false;
		double range = AttributeUtil.getValueOrDefault(entity, Attributes.ENTITY_INTERACTION_RANGE) + distance;
		return entity.getBoundingBox().distanceToSqr(target.getEyePosition()) < range * range;
	}

	public static boolean canInteractWithBlock(LivingEntity entity, BlockPos blockPos, double distance) {
		double range = AttributeUtil.getValueOrDefault(entity, Attributes.BLOCK_INTERACTION_RANGE) + distance;
		return new AABB(blockPos).distanceToSqr(entity.getEyePosition()) < range * range;
	}
	
	
	public static void releaseUsingItem(LivingEntity entity, @Nullable ServerPlayer actualPlayer) {
		Level level = entity.level(); if (level.isClientSide()) return;
		
		ItemStack item = entity.getUseItem();
		if (!item.isEmpty()) {
			ServerPlayerLivingWrapper entityWrapper = ServerPlayerLivingWrapper.create(entity, actualPlayer);
			entityWrapper.releaseUsingItem();
			entityWrapper.checkInventoryChanges();
		}
	}

}
