package rotp.core.subsystems.entity_useitem;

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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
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

	public ActionAnimIdHandsided bowAnim = new ActionAnimIdHandsided(new ActionAnimIdentifier("bow_shoot", false));

	/**
	 * One clip for both uses of a crossbow, by the hand that holds it. Its own timeline says which part is which: BUTTON_CHARGE
	 * the loading, WINDUP the hold with the string in, PERFORM the shot, RECOVERY the lowering.
	 */
	private static final ActionAnimIdHandsided CROSSBOW_CLIPS = new ActionAnimIdHandsided(new ActionAnimIdentifier("crossbow_shoot", false));

	/** The clip a Stand shoots its crossbow with, from the hand it used last. Both sides. */
	static ActionAnimIdentifier crossbowClip(LivingEntity stand) {
		return CROSSBOW_CLIPS.get(UtilFunctions.getHandSide(stand, stand.getUsedItemHand()));
	}

	/** Whether this is a request for the crossbow clip, which a Stand without one answers by going on as it is. */
	public static boolean isCrossbowClip(@Nullable ActionAnimIdentifier animId) {
		return CROSSBOW_CLIPS.left().equals(animId) || CROSSBOW_CLIPS.right().equals(animId);
	}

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
				case CROSSBOW -> action.loadsCrossbow() ? crossbowClip(stand) : super.getEntityAnim(action);
				default -> super.getEntityAnim(action);
			};
		}
		
		return super.getEntityAnim(action);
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
				phasesLength.put(ActionPhase.BUTTON_CHARGE, (float) CrossbowItem.getChargeDuration(item, user));
				phasesLength.put(ActionPhase.WINDUP, LONGEST_USE_TICKS);
				phasesLength.put(ActionPhase.PERFORM, 0F);
			}
			this.setStartingPhase();
		}

		protected ItemUsingInstance(EntityActionType ability) {
			super(ability);
			phasesLength.put(ActionPhase.PERFORM, LONGEST_USE_TICKS);
			phasesLength.put(ActionPhase.RECOVERY, 10f);
		}

		private boolean loadsCrossbow() {
			return phasesLength.getFloat(ActionPhase.WINDUP) > 0;
		}
		
		@Override
		public void onActionSet(@Nullable EntityActionInstance prevAction) {
			isPlayerEntity = performer instanceof Player;
			standUserPlayer = performer instanceof StandEntity stand && stand.getUser() instanceof ServerPlayer player ? player : null;
		}
		
		@Override
		public void actionTick() { // force stop the action if the entity has stopped using the item
			if (!level().isClientSide() && phase != ActionPhase.RECOVERY && !performer.isUsingItem()) {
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
				setPhase(ActionPhase.RECOVERY, 0);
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
