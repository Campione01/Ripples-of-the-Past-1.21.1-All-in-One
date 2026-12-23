package rotp.core.subsystems.entity_useitem;

import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.entityaction.type.SpecialEntityActionType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * An action for when a Stand clicks specific items, for example, when it throws a projectile,
 * to be able to do things like set the Stand's offset to the front of the user and then reset it.
 */
public class VanillaItemClickAsAction extends SpecialEntityActionType {

	public VanillaItemClickAsAction(ResourceLocation id) {
		super("", id);
		// Anim set overwrites the vanilla player poses, we don't want that
		this.animSet = null;
	}

	@Override
	public EntityActionInstance createActionObj() {
		return new ItemClickInstance(this);
	}

	@Override
	public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
		return action instanceof ItemClickInstance click && click.isCrossbowShot()
				? VanillaItemUseAsAction.crossbowClip(action.getPerformer()) : super.getEntityAnim(action);
	}

	public static class ItemClickInstance extends EntityActionInstance {
		private static final float LENGTH_TICKS = 10F;
		private static final float CROSSBOW_KICK_TICKS = 4F;

		protected boolean isPlayerEntity;
		protected ServerPlayer standUserPlayer;

		public ItemClickInstance() {
			this(false);
		}

		/** @param crossbowShot the click fires a loaded crossbow: as long as any other, with the shot and the lowering as phases */
		public ItemClickInstance(boolean crossbowShot) {
			this(ModSpecialActions.RMB_CLICK_ITEM.get());
			start(crossbowShot);
		}

		protected ItemClickInstance(EntityActionType ability) {
			super(ability);
			phasesLength.put(ActionPhase.RECOVERY, LENGTH_TICKS);
		}

		/** Starts the action over for one more click or projectile, server side; the caller syncs it. */
		void start(boolean crossbowShot) {
			float kickTicks = crossbowShot ? CROSSBOW_KICK_TICKS : 0F;
			phasesLength.put(ActionPhase.PERFORM, kickTicks);
			phasesLength.put(ActionPhase.RECOVERY, LENGTH_TICKS - kickTicks);
			setStartingPhase();
		}

		private boolean isCrossbowShot() {
			return phasesLength.getFloat(ActionPhase.PERFORM) > 0;
		}
		
		@Override
		public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
			return true;
		}
		
	}
	
}
