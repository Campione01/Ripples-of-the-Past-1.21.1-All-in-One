package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The velocity a motion packet built from an entity read, before vanilla cuts each axis to 3.9: {@link
 * ServerCommonPacketListenerTimeFlowMotionMixin} sends a field player that whole. A packet built from a vector, as
 * another mod builds a kick, carries none: its client takes the vector its sender chose. Not on the wire.
 */
@Mixin(ClientboundSetEntityMotionPacket.class)
public abstract class ClientboundSetEntityMotionPacketTimeFlowMixin implements TimeFlowPlayerActions.SentMotion {
	@Unique private Vec3 jojo_ripples$sentMotion;

	// Between vanilla's read and here only the cut to the packet's ints runs.
	@Inject(method = "<init>(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
	private void jojo_ripples$keepSentMotion(Entity entity, CallbackInfo ci) {
		jojo_ripples$sentMotion = entity.getDeltaMovement();
	}

	@Override
	public Vec3 jojo_ripples$sentMotion() {
		return jojo_ripples$sentMotion;
	}
}
