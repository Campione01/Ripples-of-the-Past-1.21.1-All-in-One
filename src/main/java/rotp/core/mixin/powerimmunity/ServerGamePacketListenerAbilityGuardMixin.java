package rotp.core.mixin.powerimmunity;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import rotp.core.subsystems.powerimmunity.GuardedWrites;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerAbilityGuardMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardConnectionTeleport(double x, double y, double z, float yRot, float xRot,
			Set<RelativeMovement> relative, CallbackInfo ci) {
		if (GuardedWrites.refusesPlacement(player, x, y, z, yRot, xRot, "ServerGamePacketListenerImpl#teleport")) ci.cancel();
	}
}
