package rotp.core.api.control;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;

/** Who an add-on lets stand and run on a liquid; see {@link LiquidWalkingProviders}. */
public interface LiquidWalkingProvider {
	/**
	 * Whether this liquid may carry this being now. Asked many times a tick, by queries for collision shapes too, and on
	 * both sides: the client moves its own player, so the answer may use only what the client knows as well. It changes
	 * nothing and takes nothing.
	 *
	 * @param entity the being, never null
	 * @param fluid the liquid under it, never empty
	 */
	boolean carries(LivingEntity entity, FluidState fluid);

	/**
	 * The liquid has carried this being in this tick: the place for a price and for the harm of lava. Called on the server
	 * only, once a tick of the being however often it moves in it. The core has ended its fall and set it on the ground.
	 */
	void onCarried(LivingEntity entity, FluidState fluid);
}
