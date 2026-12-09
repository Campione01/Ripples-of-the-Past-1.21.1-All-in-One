package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/** An explosion packet's push, in vanilla units, taken into the player's own velocity as the server took it. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerTimeFlowImpulseMixin {
	@WrapOperation(method = "handleExplosion", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"), require = 1)
	private void jojo_ripples$blastAtRate(LocalPlayer player, Vec3 motion, Operation<Void> original) {
		original.call(player, TimeFlowPlayerActions.motionWithImpulse(player, player.getDeltaMovement(), motion));
	}
}
