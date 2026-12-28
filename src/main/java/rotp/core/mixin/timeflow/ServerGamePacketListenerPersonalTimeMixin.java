package rotp.core.mixin.timeflow;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.subsystems.playersteering.HeldPlayer;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerPersonalTimeMixin {
	@Unique private static final String MAIN_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
			+ "Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";
	@Shadow public ServerPlayer player;
	@Shadow private int ackBlockChangesUpTo;
	@Unique @Nullable private Boolean jojo_ripples$heldShift;
	@Unique @Nullable private Boolean jojo_ripples$heldSprint;

	// "require" counts one injection for each name: without it a name vanilla does not have is left out in silence
	@Inject(method = {"handleInteract", "handleAnimate", "handleTeleportToEntityPacket", "handlePlayerAbilities",
			"handleSetBeaconPacket", "handleSelectTrade", "handleRenameItem", "handleSetCommandBlock",
			"handleSetCommandMinecart", "handleSetStructureBlock", "handleSetJigsawBlock", "handleJigsawGenerate"},
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 12)
	private void jojo_ripples$denyPersonalStopAction(CallbackInfo ci) {
		if (jojo_ripples$actionFrozen()) ci.cancel();
	}

	// their client answers a swing the mind makes with one of its own, which would begin the arm's recovery once more
	@Inject(method = {"handleInteract", "handleAnimate"},
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 2)
	private void jojo_ripples$denyHeldHands(CallbackInfo ci) {
		if (HeldPlayer.handsAreTaken(player)) ci.cancel();
	}

	@Inject(method = "handlePlayerCommand",
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 1)
	private void jojo_ripples$denyPersonalStopCommand(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
		ServerboundPlayerCommandPacket.Action action = packet.getAction();
		if (jojo_ripples$actionFrozen()) {
			// the client sends only a change of its sneak or sprint key: the last one held back is taken once time moves
			switch (action) {
				case PRESS_SHIFT_KEY, RELEASE_SHIFT_KEY ->
						jojo_ripples$heldShift = action == ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY;
				case START_SPRINTING, STOP_SPRINTING ->
						jojo_ripples$heldSprint = action == ServerboundPlayerCommandPacket.Action.START_SPRINTING;
				default -> {}
			}
			ci.cancel();
			return;
		}
		switch (action) {
			case PRESS_SHIFT_KEY, RELEASE_SHIFT_KEY -> jojo_ripples$heldShift = null;
			case START_SPRINTING, STOP_SPRINTING -> jojo_ripples$heldSprint = null;
			case OPEN_INVENTORY -> {
				if (EntityTimeRates.isPersonallyFrozen(player.getVehicle())) ci.cancel();
			}
			default -> {}
		}
	}

	@Inject(method = "tick", at = @At("HEAD"), require = 1)
	private void jojo_ripples$takeHeldPlayerCommands(CallbackInfo ci) {
		if ((jojo_ripples$heldShift != null || jojo_ripples$heldSprint != null) && !jojo_ripples$actionFrozen()) {
			if (jojo_ripples$heldShift != null) player.setShiftKeyDown(jojo_ripples$heldShift);
			if (jojo_ripples$heldSprint != null) player.setSprinting(jojo_ripples$heldSprint);
			jojo_ripples$heldShift = null;
			jojo_ripples$heldSprint = null;
		}
	}

	@Inject(method = {"updateBookContents", "signBook", "updateSignText"}, at = @At("HEAD"), cancellable = true, require = 3)
	private void jojo_ripples$denyPersonalStopTextEdit(CallbackInfo ci) {
		if (jojo_ripples$actionFrozen()) ci.cancel();
	}

	@Inject(method = {"handlePlayerInput", "handlePaddleBoat"},
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 2)
	private void jojo_ripples$denyPersonalStopRidingInput(CallbackInfo ci) {
		if (jojo_ripples$actionFrozen() || EntityTimeRates.isPersonallyFrozen(player.getRootVehicle())) {
			ci.cancel();
		}
	}

	@Inject(method = {"handleContainerClick", "handleContainerButtonClick", "handleContainerSlotStateChanged",
			"handlePlaceRecipe", "handleSetCreativeModeSlot", "handlePickItem", "handleSetCarriedItem"},
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 7)
	private void jojo_ripples$denyPersonalStopInventory(CallbackInfo ci) {
		if (jojo_ripples$handsAreBound()) {
			player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
			player.containerMenu.sendAllDataToRemote();
			ci.cancel();
		}
	}

	@Inject(method = "handlePlayerAction",
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 1)
	private void jojo_ripples$denyPersonalStopPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
		// what was dug at when the hands were taken is let go of
		if (jojo_ripples$actionFrozen() || HeldPlayer.handsAreTaken(player)
				&& packet.getAction() != ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK) {
			if (packet.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
					&& TimeStopRestrictions.isHeldByAbsoluteStop(player)) {
				player.stopUsingItem();
			}
			switch (packet.getAction()) {
				case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK ->
						jojo_ripples$resyncFrozenBlock(packet.getSequence(), packet.getPos());
				default -> player.containerMenu.sendAllDataToRemote();
			}
			ci.cancel();
		}
	}

	@Inject(method = "handleUseItem",
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 1)
	private void jojo_ripples$denyPersonalStopUse(ServerboundUseItemPacket packet, CallbackInfo ci) {
		if (jojo_ripples$handsAreBound()) {
			ackBlockChangesUpTo = Math.max(ackBlockChangesUpTo, packet.getSequence());
			player.containerMenu.sendAllDataToRemote();
			ci.cancel();
		}
	}

	@Inject(method = "handleUseItemOn",
			at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER), cancellable = true, require = 1)
	private void jojo_ripples$denyPersonalStopUseOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
		if (jojo_ripples$handsAreBound()) {
			BlockPos hit = packet.getHitResult().getBlockPos();
			jojo_ripples$resyncFrozenBlock(packet.getSequence(), hit);
			jojo_ripples$resyncFrozenBlock(packet.getSequence(), hit.relative(packet.getHitResult().getDirection()));
			player.containerMenu.sendAllDataToRemote();
			ci.cancel();
		}
	}

	@Unique
	private boolean jojo_ripples$actionFrozen() {
		return EntityTimeRates.isPersonallyFrozen(player) || TimeStopRestrictions.isHeldByAbsoluteStop(player);
	}

	/** Frozen, or somebody else moves the player's hands. */
	@Unique
	private boolean jojo_ripples$handsAreBound() {
		return jojo_ripples$actionFrozen() || HeldPlayer.handsAreTaken(player);
	}

	@Unique
	private void jojo_ripples$resyncFrozenBlock(int sequence, BlockPos pos) {
		ackBlockChangesUpTo = Math.max(ackBlockChangesUpTo, sequence);
		if (player.level().hasChunkAt(pos) && player.canInteractWithBlock(pos, 1.0D)) {
			player.connection.send(new ClientboundBlockUpdatePacket(player.level(), pos));
		}
	}
}
