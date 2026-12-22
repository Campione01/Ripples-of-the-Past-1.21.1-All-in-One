package rotp.core.impl.stands.hierophant;

import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.world.entity.LivingEntity;

/** How the user moves the body Hierophant Green is in. Server thread. */
interface PuppetReins {

	/** Moves the body from now on, or says that it was refused: then nothing has changed. */
	boolean take();

	/** The body is its own again; nothing happens when the user does not move it. */
	void letGo();

	boolean isHeld();

	static PuppetReins of(LivingEntity user, LivingEntity body) {
		return new OfCreature(user, body);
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
