package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerAbilityGuardMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "teleport(DDDFFLjava/util/Set;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardConnectionTeleport(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(player, Kind.DISPLACEMENT, "ServerGamePacketListenerImpl#teleport")) ci.cancel();
	}
}
