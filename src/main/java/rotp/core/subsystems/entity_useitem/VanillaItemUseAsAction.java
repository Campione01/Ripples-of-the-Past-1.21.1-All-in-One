package rotp.core.subsystems.entity_useitem;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier.ActionAnimIdHandsided;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.entityaction.type.SpecialEntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.UtilFunctions;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;

/**
 * Lets the mod's action system know that the entity is in the middle of using an item via the vanilla system
 * (drawing a bow, charging a crossbow, eating, etc.).
 */
public class VanillaItemUseAsAction extends SpecialEntityActionType {

	public VanillaItemUseAsAction(ResourceLocation id) {
		super("", id);
		// Anim set overwrites the vanilla player poses, we don't want that
		this.animSet = null;
	}

	@Override
	public EntityActionInstance createActionObj() {
		return new ItemUsingInstance(this);
	}

	private static final ActionAnimIdHandsided BOW_CLIPS = clips("bow_shoot");
	public ActionAnimIdHandsided bowAnim = BOW_CLIPS;

	/*
	 * One clip for all of a use, by the hand that holds the item. The clip's own timeline says which part is which: of a crossbow
	 * and a trident BUTTON_CHARGE is the loading or raising, WINDUP the hold, PERFORM the shot and RECOVERY the lowering, of the
	 * others PERFORM is the use and RECOVERY the lowering.
	 */
	private static final ActionAnimIdHandsided CROSSBOW_CLIPS = clips("crossbow_shoot");
	private static final ActionAnimIdHandsided TRIDENT_CLIPS = clips("trident_throw");
	private static final ActionAnimIdHandsided SHIELD_CLIPS = clips("shield_block");
	private static final ActionAnimIdHandsided CONSUME_CLIPS = clips("item_consume");
	private static final ActionAnimIdHandsided TO_FACE_CLIPS = clips("item_to_face");
	private static final ActionAnimIdHandsided THROW_CLIPS = clips("item_throw");
	private static final ActionAnimIdHandsided REACH_CLIPS = clips("item_use");
	private static final List<ActionAnimIdHandsided> ITEM_CLIPS = List.of(
			CROSSBOW_CLIPS, TRIDENT_CLIPS, SHIELD_CLIPS, CONSUME_CLIPS, TO_FACE_CLIPS, THROW_CLIPS, REACH_CLIPS);

	private static final Set<String> HELD_ITEM_CLIP_NAMES = Stream.concat(Stream.of(BOW_CLIPS), ITEM_CLIPS.stream())
			.flatMap(clips -> Stream.of(clips.left().name(), clips.right().name(), withoutSide(clips.left().name())))
			.collect(Collectors.toUnmodifiableSet());

	private static String withoutSide(String clip) {
		return clip.substring(0, clip.lastIndexOf('_'));
	}

	private static ActionAnimIdHandsided clips(String name) {
		return new ActionAnimIdHandsided(new ActionAnimIdentifier(name, false));
	}

	/** The clip for a thing thrown or a crossbow shot from the hand the Stand used last. Both sides. */
	static ActionAnimIdentifier clickClip(LivingEntity stand) {
		boolean crossbow = stand.getItemInHand(stand.getUsedItemHand()).getUseAnimation() == UseAnim.CROSSBOW;
		return usedHandClip(crossbow ? CROSSBOW_CLIPS : THROW_CLIPS, stand);
	}

	/** The clip for a hand that reaches out: a placed block, a bucket, a tool, a dropped item. Both sides. */
	public static ActionAnimIdentifier reachClip(LivingEntity stand, InteractionHand hand) {
		return REACH_CLIPS.get(UtilFunctions.getHandSide(stand, hand));
	}

	private static ActionAnimIdentifier usedHandClip(ActionAnimIdHandsided clips, LivingEntity stand) {
		return clips.get(UtilFunctions.getHandSide(stand, stand.getUsedItemHand()));
	}

	/**
	 * Whether this is a request for one of the clips every Stand with hands has for the items it uses; one without hands
	 * answers it by going on as it is.
	 */
	public static boolean isItemClip(@Nullable ActionAnimIdentifier animId) {
		return animId != null && ITEM_CLIPS.stream().anyMatch(clips -> clips.left().equals(animId) || clips.right().equals(animId));
	}

	/** Whether a Stand that plays this clip is using an item (a bow's included), so the clip's keys on the item points aim it. */
	public static boolean movesHeldItem(@Nullable ActionAnimIdentifier playedClip) {
		return playedClip != null && HELD_ITEM_CLIP_NAMES.contains(playedClip.name());
	}

	/** Every request {@link #isItemClip} knows, for both hands. */
	@ApiStatus.Internal
	public static List<ActionAnimIdentifier> itemClips() {
		return ITEM_CLIPS.stream().flatMap(clips -> Stream.of(clips.left(), clips.right())).toList();
	}

	/** Null for a use without a pose of its own, which lets the performer go on as it is. */
	@Nullable
	@Override
	public ActionAnimIdentifier getEntityAnim(EntityActionInstance _action) {
		ItemUsingInstance action = (ItemUsingInstance) _action;
		
		LivingEntity stand = action.getPerformer();
		// FIXME isn't true for the first few frames
		if (stand.isUsingItem()) {
			ItemStack usedItem = stand.getUseItem();
			action.usedItem = usedItem;
			action.vanillaAnim = usedItem.getUseAnimation();
			action.useHand = getItemInHand(stand, HumanoidArm.LEFT) == usedItem ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		}
		
		if (action.vanillaAnim != null) {
			return switch (action.vanillaAnim) {
				case BOW -> bowAnim.get(action.useHand);
				case CROSSBOW -> action.isCharged() ? usedHandClip(CROSSBOW_CLIPS, stand) : null;
				case SPEAR -> action.isCharged() ? usedHandClip(TRIDENT_CLIPS, stand) : null;
				case BLOCK -> usedHandClip(SHIELD_CLIPS, stand);
				case EAT, DRINK -> usedHandClip(CONSUME_CLIPS, stand);
				case TOOT_HORN, SPYGLASS -> usedHandClip(TO_FACE_CLIPS, stand);
				default -> null;
			};
		}
		
		return null;
	}
	
	public static ItemStack getItemInHand(LivingEntity entity, HumanoidArm hand) {
		return entity.getItemBySlot(hand == entity.getMainArm() ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
	}

	public static class ItemUsingInstance extends EntityActionInstance {
		private static final float LONGEST_USE_TICKS = 72000F;
		protected boolean isPlayerEntity;
		protected ServerPlayer standUserPlayer;
		private final ItemUseReleaseGuard releaseGuard =
				new ItemUseReleaseGuard();
		private boolean projectileLeft;
		
		protected ItemStack usedItem;
		UseAnim vanillaAnim;
		HumanoidArm useHand;

		public ItemUsingInstance() {
			this(ModSpecialActions.RMB_USING_ITEM.get());
			this.setStartingPhase();
		}

		/** @param user the entity that has just started to use an item, which sets the action's phases; server side */
		public ItemUsingInstance(LivingEntity user) {
			this(ModSpecialActions.RMB_USING_ITEM.get());
			ItemStack item = user.getUseItem();
			if (item.getItem() instanceof CrossbowItem) {
				setChargeTicks(CrossbowItem.getChargeDuration(item, user), 0F);
			}
			else if (item.getUseAnimation() == UseAnim.SPEAR) {
				setChargeTicks(TridentItem.THROW_THRESHOLD_TIME, VanillaItemClickAsAction.KICK_TICKS);
			}
			this.setStartingPhase();
		}

		private void setChargeTicks(float chargeTicks, float shotTicks) {
			phasesLength.put(ActionPhase.BUTTON_CHARGE, chargeTicks);
			phasesLength.put(ActionPhase.WINDUP, LONGEST_USE_TICKS);
			phasesLength.put(ActionPhase.PERFORM, shotTicks);
			phasesLength.put(ActionPhase.RECOVERY, VanillaItemClickAsAction.LENGTH_TICKS - shotTicks);
		}

		protected ItemUsingInstance(EntityActionType ability) {
			super(ability);
			phasesLength.put(ActionPhase.PERFORM, LONGEST_USE_TICKS);
			phasesLength.put(ActionPhase.RECOVERY, VanillaItemClickAsAction.LENGTH_TICKS);
		}

		// loaded or raised first, then held: the shot is not part of the use
		private boolean isCharged() {
			return phasesLength.getFloat(ActionPhase.WINDUP) > 0;
		}

		private boolean isStillUsing() {
			return isCharged() ? phase == ActionPhase.BUTTON_CHARGE || phase == ActionPhase.WINDUP : phase == ActionPhase.PERFORM;
		}

		void onProjectileLeft() {
			projectileLeft = true;
		}
		
		@Override
		public void onActionSet(@Nullable EntityActionInstance prevAction) {
			isPlayerEntity = performer instanceof Player;
			standUserPlayer = performer instanceof StandEntity stand && stand.getUser() instanceof ServerPlayer player ? player : null;
		}
		
		@Override
		public void actionTick() { // force stop the action if the entity has stopped using the item
			if (!level().isClientSide() && isStillUsing() && !performer.isUsingItem()) {
				setPhase(ActionPhase.RECOVERY, 0);
				syncPhaseChanges();
			}
		}

		@Override
		public void onActionCleared(@Nullable EntityActionInstance newAction) {
			releaseUsingItemOnce();
		}
		
		@Override
		public void onButtonStopHold() { // lets stands shoot bows and throw tridents when the client releases RMB
			if (releaseUsingItemOnce()) {
				setPhase(isCharged() && projectileLeft ? ActionPhase.PERFORM : ActionPhase.RECOVERY, 0);
				syncPhaseChanges();
			}
		}

		private boolean releaseUsingItemOnce() {
			if (level().isClientSide()
					|| isPlayerEntity
					|| !releaseGuard.beginRelease()) {
				return false;
			}
			if (canceledByAbsoluteStop || TimeStopRestrictions.isHeldByAbsoluteStop(performer)
					|| TimeStopRestrictions.blocksStandInput(standUserPlayer)) {
				performer.stopUsingItem();
				return false;
			}
			ServerSideLivingClick.releaseUsingItem(
					performer, standUserPlayer);
			return true;
		}
		
		@Override
		public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
			return true;
		}
		
	}

	@ApiStatus.Internal
	static final class ItemUseReleaseGuard {
		private boolean released;

		boolean beginRelease() {
			if (released) {
				return false;
			}
			released = true;
			return true;
		}
	}
	
}
