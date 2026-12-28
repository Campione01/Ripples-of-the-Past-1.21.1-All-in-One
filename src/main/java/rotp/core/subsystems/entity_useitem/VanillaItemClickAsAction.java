package rotp.core.subsystems.entity_useitem;

import javax.annotation.Nullable;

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

	/** What follows a click or a use: the arm's own time, not the item's. */
	static final float LENGTH_TICKS = 10F;
	/** The part of {@link #LENGTH_TICKS} in which a throw goes through or a shot kicks. */
	static final float KICK_TICKS = 4F;

	public VanillaItemClickAsAction(ResourceLocation id) {
		super("", id);
		// Anim set overwrites the vanilla player poses, we don't want that
		this.animSet = null;
	}

	@Override
	public EntityActionInstance createActionObj() {
		return new ItemClickInstance(this);
	}

	/** Null for a click without a pose of its own, which lets the performer go on as it is. */
	@Nullable
	@Override
	public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
		return action instanceof ItemClickInstance click && click.isPosed() ? VanillaItemUseAsAction.clickClip(action.getPerformer()) : null;
	}

	public static class ItemClickInstance extends EntityActionInstance {
		protected boolean isPlayerEntity;
		protected ServerPlayer standUserPlayer;

		public ItemClickInstance() {
			this(false);
		}

		/** @param posed the click throws the item or fires a crossbow: as long as any other, with the throw or shot as a phase */
		public ItemClickInstance(boolean posed) {
			this(ModSpecialActions.RMB_CLICK_ITEM.get());
			start(posed);
		}

		protected ItemClickInstance(EntityActionType ability) {
			super(ability);
			phasesLength.put(ActionPhase.RECOVERY, LENGTH_TICKS);
		}

		/** Starts the action over for one more click or projectile, server side; the caller syncs it. */
		void start(boolean posed) {
			float kickTicks = posed ? KICK_TICKS : 0F;
			phasesLength.put(ActionPhase.PERFORM, kickTicks);
			phasesLength.put(ActionPhase.RECOVERY, LENGTH_TICKS - kickTicks);
			setStartingPhase();
		}

		private boolean isPosed() {
			return phasesLength.getFloat(ActionPhase.PERFORM) > 0;
		}
		
		@Override
		public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
			return true;
		}
		
	}
	
}
