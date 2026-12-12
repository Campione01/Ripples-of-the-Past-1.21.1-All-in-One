package rotp.core.mixin.timeflow;

import java.util.Set;
import java.util.function.IntConsumer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.control.PlayerFlightTransit.ExternalTeleport;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerFlightTransitMixin implements PlayerFlightTransit.ConnectionAccess {
	@Unique private static final String THREAD_CHECK = "Lnet/minecraft/network/protocol/PacketUtils;"
			+ "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;"
			+ "Lnet/minecraft/server/level/ServerLevel;)V";
	@Unique private static final String TELEPORT = "teleport(DDDFFLjava/util/Set;)V";
	@Unique private boolean jojo_ripples$ownFlightTeleport;
	@Shadow public ServerPlayer player;
	@Shadow private Vec3 awaitingPositionFromClient;
	@Shadow private int awaitingTeleport;
	@Shadow private boolean clientIsFloating;
	@Shadow private int aboveGroundTickCount;
	@Shadow public abstract void resetPosition();
	@Shadow public abstract void teleport(double x, double y, double z, float yaw, float pitch, Set<RelativeMovement> relative);

	// Native invalid-packet and pending-teleport handling run before this point.
	@Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;isPassenger()Z"), cancellable = true)
	private void jojo_ripples$holdBodyPosition(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		if (PlayerFlightTransit.blocksMove(player)) {
			jojo_ripples$clearFloating();
			ci.cancel();
		}
	}

	@Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerPlayer;setKnownMovement(Lnet/minecraft/world/phys/Vec3;)V",
			shift = At.Shift.AFTER))
	private void jojo_ripples$measureAcceptedMove(ServerboundMovePlayerPacket packet, CallbackInfo ci,
			@Local Vec3 displacement) {
		if (packet.hasPosition()) {
			PlayerFlightTransit.acceptedMove(player, displacement);
		}
	}

	@Inject(method = { "handlePlayerAction", "handleUseItemOn", "handleUseItem", "handleInteract",
			"handleContainerClick", "handleContainerButtonClick", "handleContainerSlotStateChanged", "handlePlaceRecipe",
			"handleSetCreativeModeSlot", "handlePlayerAbilities" },
			at = @At(value = "INVOKE", target = THREAD_CHECK, shift = At.Shift.AFTER), cancellable = true, require = 10)
	private void jojo_ripples$holdBodyActions(CallbackInfo ci) {
		if (PlayerFlightTransit.holdsBody(player)) {
			ci.cancel();
		}
	}

	@Inject(method = "handlePlayerCommand", at = @At(value = "INVOKE", target = THREAD_CHECK, shift = At.Shift.AFTER),
			cancellable = true)
	private void jojo_ripples$keepMovementInput(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
		if (PlayerFlightTransit.holdsBody(player)) {
			switch (packet.getAction()) {
				case START_SPRINTING, STOP_SPRINTING, PRESS_SHIFT_KEY, RELEASE_SHIFT_KEY -> { }
				default -> ci.cancel();
			}
		}
	}

	@WrapOperation(method = "updateAwaitingTeleport", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"))
	private void jojo_ripples$keepFlightOnNativeTeleportRetry(ServerGamePacketListenerImpl listener, double x, double y,
			double z, float yaw, float pitch, Operation<Void> original) {
		jojo_ripples$ownFlightTeleport = PlayerFlightTransit.resendingTeleport(player, jojo_ripples$nextTeleportId());
		try {
			original.call(listener, x, y, z, yaw, pitch);
		} finally {
			jojo_ripples$ownFlightTeleport = false;
		}
	}

	@WrapMethod(method = TELEPORT)
	private void jojo_ripples$handleExternalFlightTeleport(double x, double y, double z, float yaw, float pitch,
			Set<RelativeMovement> relative, Operation<Void> original) {
		ExternalTeleport interruption = jojo_ripples$ownFlightTeleport ? null : PlayerFlightTransit.externalTeleport(player);
		original.call(x, y, z, yaw, pitch, interruption != null && interruption.absolute() ? Set.of() : relative);
		if (interruption != null) {
			interruption.afterPacket().run();
		}
	}

	@Inject(method = "handleAcceptTeleportPacket", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
			target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;awaitingPositionFromClient:Lnet/minecraft/world/phys/Vec3;",
			shift = At.Shift.AFTER))
	private void jojo_ripples$confirmedFlightTeleport(ServerboundAcceptTeleportationPacket packet, CallbackInfo ci) {
		PlayerFlightTransit.confirmedTeleport(player, packet.getId());
	}

	@Override
	public boolean rotp$awaitingFlightTeleport() {
		return awaitingPositionFromClient != null;
	}

	@Override
	public void rotp$flightTeleport(Vec3 position, float yaw, float pitch, IntConsumer beforePacket) {
		beforePacket.accept(jojo_ripples$nextTeleportId());
		jojo_ripples$ownFlightTeleport = true;
		try {
			teleport(position.x, position.y, position.z, yaw, pitch, Set.of());
			resetPosition();
			jojo_ripples$clearFloating();
		} finally {
			jojo_ripples$ownFlightTeleport = false;
		}
	}

	@Unique
	private int jojo_ripples$nextTeleportId() {
		int nextId = awaitingTeleport + 1;
		return nextId == Integer.MAX_VALUE ? 0 : nextId;
	}

	@Unique
	private void jojo_ripples$clearFloating() {
		clientIsFloating = false;
		aboveGroundTickCount = 0;
	}
}
