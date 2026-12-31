package rotp.core.impl.stands._entitybase;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.entity.HeldInPlace;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandGrabFallbacks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItemDataComponents;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.OriginalItemPosComponent;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.AimingEntity;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions.ItemUtil;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.hierophant.HierophantPuppetEffect;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

public class StandEntityGrabAbility extends StandEntityAbility {
	private static final float STAMINA_COST = 10.0F;

	public StandEntityGrabAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId, StandEntityGrab::new);
		usageGroup = AbilityUsageGroup.COMBAT;
		setDefaultPhaseLength(ActionPhase.WINDUP, 9);
		noFinisherBarDecay = true;
	}

	@Override
	public boolean isAbilityAvailable(Power<?> context) {
		return super.isAbilityAvailable(context) && StandUtil.getStandGrabTarget(context) == null;
	}

	public static class StandEntityGrab extends EntityActionInstance {
		private static final double BLOCKS_AHEAD = 2;
		/** Server: the Stand goes to what {@link StandGrabFallbacks} names, for nothing was in reach at the press or since. */
		private boolean reachesElsewhere;

		public StandEntityGrab(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void onActionSet(EntityActionInstance prevAction) {
			// The server says where to; a client may see something else in reach, and keeps the place sent with the action.
			if (!level().isClientSide() || getSyncedStandOffset() == null) {
				Vec3 elsewhere = performer instanceof StandEntity standEntity ? placeElsewhere(standEntity) : null;
				reachesElsewhere = elsewhere != null;
				if (reachesElsewhere) {
					setStandOffset(elsewhere, StandOffsetFromUser.Rotations.HEAD, ((StandEntity) performer).isArmsOnlyMode());
				}
				else {
					goAhead();
				}
			}
			keepStandAimedAtTarget();
			aimAs = AimingEntity.STAND;
			tossStandHeldItems(EquipmentSlot.OFFHAND);
		}

		private void goAhead() {
			setStandOffset(0, BLOCKS_AHEAD, StandOffsetFromUser.Rotations.HEAD_XY, false);
		}

		@Override
		public void actionTick() {
			if (reachesElsewhere && getPhase() == ActionPhase.WINDUP && performer instanceof StandEntity standEntity
					&& placeElsewhere(standEntity) == null) {
				reachesElsewhere = false;
				goAhead();
				standEntity.offsetFromUser.syncToTracking();
			}
		}

		/** Where the Stand goes instead of ahead of its user: to the side of what it may reach for elsewhere, with nothing ahead. */
		@Nullable
		private static Vec3 placeElsewhere(StandEntity standEntity) {
			LivingEntity user = standEntity.getUser();
			return user != null && !standEntity.isManuallyControlled()
					&& StandGrabFallbacks.find(standEntity, user) instanceof HeldInPlace held && !isAnythingAhead(standEntity, user)
					? held.holderPlace() : null;
		}

		private static boolean isAnythingAhead(StandEntity standEntity, LivingEntity user) {
			double reach = BLOCKS_AHEAD * standEntity.offsetFromUser.horizontalScale(user)
					+ standEntity.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
			return HitResultUtil.clip(user.getEyePosition(), user.getLookAngle(),
					standEntity.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE), reach, standEntity.level(),
					entity -> canTake(standEntity, user, entity), user, 0, ClipContext.Block.OUTLINE).getType() != TargetType.EMPTY;
		}

		private static boolean canTake(StandEntity standEntity, @Nullable LivingEntity user, Entity entity) {
			return !entity.is(user) && StandEntityPunchAbility.canStandHit(standEntity, entity)
					&& !(entity instanceof LivingEntity living && (
							LivingComponentGrab.getEntityGrabbedBy(living) != null
							|| LivingComponentGrab.getEntityGrabbing(living) != null));
		}

		@Override
		public void actionPerformStart() {
			Level level = level();
			if (performer instanceof StandEntity standEntity) {
				LivingEntity user = standEntity.getUser();
				ActionTarget target = HitResultUtil.clipEntityLook(standEntity, entity -> canTake(standEntity, user, entity), 0);
				if (target.getType() != TargetType.ENTITY) {
					target = blockInView(standEntity, user);
				}
				if (target.getType() == TargetType.EMPTY && user != null && !standEntity.isManuallyControlled()
						&& (reachesElsewhere || level.isClientSide())) {
					LivingEntity elsewhere = StandGrabFallbacks.find(standEntity, user);
					if (elsewhere != null) {
						target = new ActionTarget(elsewhere);
					}
				}
				if (!level.isClientSide()) {
					switch (target.getType()) {
						case ENTITY -> {
							Entity targetEntity = target.getMainEntity();
							if (targetEntity instanceof LivingEntity targetLiving) {
								LivingComponentGrab standGrab = performer.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
								if (standGrab != null) {
									tossStandHeldItems(EquipmentSlot.OFFHAND);
									standGrab.setGrabTarget(HierophantPuppetEffect.pulledOut(targetLiving, standEntity));
								}
							}
						}
						case BLOCK -> grabBlock(level, standEntity, user, target.getBlockPos());
						default -> {}
					}

					StandPower standPower = StandPower.get(getPowerUser());
					if (standPower != null) {
						standPower.consumeStamina(STAMINA_COST);
					}
				}

				if (target.getType() == TargetType.ENTITY) {
					standRotationTarget = target;
				}
				else {
					aimAs = AimingEntity.CAMERA_ENTITY;
				}
				if (level.isClientSide() && standEntity.clientStuff != null) {
					// a client tells a miss by its own look; an entity the server grabs anyway takes the hold pose instead
					standEntity.clientStuff.grabMissTick = target.getType() == TargetType.ENTITY
							&& target.getMainEntity() instanceof LivingEntity ? -1 : standEntity.tickCount;
				}
			}
		}

		/*
		 * The block the crosshair is on (the vanilla pick, from the eyes of whoever the view is from), within the Stand's
		 * reach: the Stand's own eyes stand ahead of or beside its user and would take a neighbouring block.
		 */
		private static ActionTarget blockInView(StandEntity standEntity, @Nullable LivingEntity user) {
			LivingEntity viewer = user != null && !standEntity.isManuallyControlled() ? user : standEntity;
			return HitResultUtil.clip(viewer.getEyePosition(), viewer.getLookAngle(),
					standEntity.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE), 0, standEntity.level(),
					entity -> false, viewer, 0, ClipContext.Block.OUTLINE);
		}

		private void grabBlock(Level level, StandEntity standEntity, LivingEntity user, BlockPos blockPos) {
			BlockState blockState = level.getBlockState(blockPos);
			double standStrength = standEntity.getAttackDamage();
			boolean canGrab = StandStatFormulas.canGrabBlock(standStrength, blockState, level, blockPos);
			if (!canGrab) {
				float hardness = blockState.getDestroySpeed(level, blockPos);
				if (hardness > 0 && user != null) {
					JojoModUtil.sendOverlayMsg(user, ConditionCheck.message("grab_block.too_hard"));
				}
				return;
			}

			ServerLevel serverLevel = (ServerLevel) level;
			List<ItemStack> items = mayTake(serverLevel, blockPos, blockState, standEntity, user)
					? ItemUtil.turnBlockToItem(blockState, serverLevel, blockPos, standEntity) : List.of();
			ItemStack blockItem = items.size() == 1 ? items.get(0) : ItemStack.EMPTY;
			if (blockItem.isEmpty() || blockItem.getCount() != 1) {
				if (user != null) {
					JojoModUtil.sendOverlayMsg(user, ConditionCheck.message("grab_block.weird_drops"));
				}
				return;
			}

			addOriginalPos(blockItem, blockPos, serverLevel);

			ItemTracker itemTracker = ItemTracking.getItemTracking(level).startTracking(blockItem, serverLevel);
			if (itemTracker != null) {
				itemTracker.context = "grabbed_block";
			}

			Optional<BlockEntity> blockEntity = Optional.ofNullable(level.getBlockEntity(blockPos));
			level.removeBlock(blockPos, false);
			CrazyDRestoreTerrainAbility.rememberBrokenBlock(level, blockPos, blockState, blockEntity, Collections.singletonList(blockItem));

			tossStandHeldItems(EquipmentSlot.OFFHAND);
			standEntity.setItemInHand(InteractionHand.OFF_HAND, blockItem);
		}

		/** What keeps the user's own hands off a block keeps their Stand's off it: Adventure mode, the spawn's protection, a claim. */
		private static boolean mayTake(ServerLevel level, BlockPos blockPos, BlockState blockState, StandEntity standEntity,
				@Nullable LivingEntity user) {
			return StandBlockBreaking.handsMayBreak(standEntity, blockPos)
					&& !(user instanceof Player player && !level.mayInteract(player, blockPos))
					&& EventHooks.onEntityDestroyBlock(standEntity, blockPos, blockState);
		}
	}

	public static void addOriginalPos(ItemStack item, BlockPos blockPos, ServerLevel level) {
		item.set(ModItemDataComponents.ORIGINAL_POS, new OriginalItemPosComponent(blockPos, level.dimension()));
		item.set(DataComponents.ITEM_NAME, Component.translatable("jojo_ripples.item.grabbed_block.name",
				item.getHoverName(),
				ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", blockPos.getX(), blockPos.getY(), blockPos.getZ()))
						.withStyle(ChatFormatting.BOLD, ChatFormatting.GREEN)));
	}

	@Override
	public float getStaminaCost(Power<?> context) {
		return STAMINA_COST;
	}
}
