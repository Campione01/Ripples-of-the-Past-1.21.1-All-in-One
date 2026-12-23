package rotp.core.impl.stands.hierophant;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** How the user moves the body Hierophant Green is in. Server thread. */
interface PuppetReins {

	/** Moves the body from now on, or says that it was refused: then nothing has changed. */
	boolean take();

	/** The body is its own again while Hierophant Green stays inside; nothing happens when the user does not move it. */
	void letGo();

	boolean isHeld();

	/** Hierophant Green comes out: the body is given back for good. */
	default void end() {
		letGo();
	}

	/** Once in every tick of the stay, which may cost its user something: why it is over, null while it is not. */
	@Nullable
	default PuppetEnd findReasonToEnd() {
		return null;
	}

	/** The hold on a player's body, null for a creature's. */
	@Nullable
	default Lease lease() {
		return null;
	}

	static PuppetReins of(StandPower power, LivingEntity body) {
		return body instanceof ServerPlayer player ? new PlayerReins(power, player) : new OfCreature(power.getUser(), body);
	}

	record OfCreature(LivingEntity user, LivingEntity body) implements PuppetReins {

		@Override
		public boolean take() {
			if (!EntityComponentController.tryControl(user, body, EntityComponentController.TYPE_MOB)) {
				return false;
			}
			SteeredMob steered = SteeredMob.of(body);
			if (steered != null) {
				steered.whenItStrikes(() -> PuppetMouth.gleam(body, user));
			}
			return true;
		}

		@Override
		public void letGo() {
			if (isHeld()) {
				EntityComponentController.setControlTarget(user, null, null);
			}
		}

		@Override
		public boolean isHeld() {
			return EntityComponentController.getControlTarget(user) == body;
		}
	}
}
