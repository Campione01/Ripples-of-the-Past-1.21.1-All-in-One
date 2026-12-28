package rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.entity.vehicle.Boat;

@Mixin(Boat.class)
public interface BoatInvoker {
	/** Rows by the boat's inputs; vanilla only calls it on the client of a player at the oars. */
	@Invoker("controlBoat") void callControlBoat();
}
