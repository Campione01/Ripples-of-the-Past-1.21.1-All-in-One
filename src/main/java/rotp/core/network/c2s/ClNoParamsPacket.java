package rotp.core.network.c2s;

import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.PacketsRegister;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.mechanics.clothes.container.PlayerClothesMenu;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.EnumUtil;
import rotp.core.util.mod.IPlayerLeap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ClNoParamsPacket(PacketType packetType) implements CustomPacketPayload {
	private static final Map<PacketType, ClNoParamsPacket> INSTANCES = EnumUtil.makeEnumMap(PacketType.class, ClNoParamsPacket::new);

	public static ClNoParamsPacket of(PacketType packetType) {
		return INSTANCES.get(packetType);
	}

	/**
	 * The server's part of a Stand leap the client made (1.16 ClOnLeapPacket): the cooldown, and the motion only of a
	 * vehicle the player does not drive. The client moves the player and the vehicle he drives.
	 */
	@ApiStatus.Internal
	public static boolean onStandLeap(Player player) {
		StandPower standPower = StandPower.get(player);
		if (standPower == null || !standPower.canLeap()) {
			return false;
		}
		float leapStrength = standPower.leapStrength();
		if (leapStrength <= 0) {
			return false;
		}
		player.setShiftKeyDown(false);
		player.hasImpulse = true;
		standPower.onLeap();
		IPlayerLeap.onLeapFixWrongMovement(player);
		leapUndrivenVehicle(player, leapStrength);
		return true;
	}

	/** The same for the player power, checked on the ground where the client leapt: the vehicle when riding. */
	@ApiStatus.Internal
	public static boolean onPlayerPowerLeap(Player player) {
		PlayerPower playerPower = PlayerPower.get(player);
		boolean leapAccepted = false;
		Entity vehicle = player.getVehicle();
		// a rider's own onGround is never updated on the server
		Entity leapt = vehicle != null ? vehicle : player;
		boolean validLeapState = player.isAlive() && !player.isSpectator()
				&& !player.isFallFlying() && leapt.onGround();
		if (validLeapState && playerPower != null && playerPower.canLeap()) {
			float leapStrength = playerPower.leapStrength();
			if (leapStrength > 0) {
				player.setShiftKeyDown(false);
				player.hasImpulse = true;
				playerPower.onLeap();
				IPlayerLeap.onLeapFixWrongMovement(player);
				leapUndrivenVehicle(player, leapStrength);
				leapAccepted = true;
			}
		}
		if (!leapAccepted && playerPower != null) {
			playerPower.syncLeapCooldown();
		}
		return leapAccepted;
	}

	private static void leapUndrivenVehicle(Player player, float leapStrength) {
		Entity vehicle = player.getVehicle();
		if (vehicle != null && vehicle.getControllingPassenger() != player) {
			StandUtil.leap(vehicle, leapStrength);
		}
	}

	private static CustomPacketPayload.Type<ClNoParamsPacket> type;

	public static class Handler implements PacketsRegister.PacketCodecHandler<ClNoParamsPacket> {

		public Handler(ResourceLocation packetId) { 
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<ClNoParamsPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, ClNoParamsPacket> reader() {
			return STREAM_CODEC;
		}


		public static final StreamCodec<FriendlyByteBuf, ClNoParamsPacket> STREAM_CODEC = NeoForgeStreamCodecs.enumCodec(PacketType.class)
				.map(ClNoParamsPacket::of, ClNoParamsPacket::packetType);

		@Override
		public void handle(ClNoParamsPacket payload, IPayloadContext context) {
			Player player = context.player();
			if (EntityTimeRates.isPersonallyFrozen(player)) return;
			switch (payload.packetType) {
				case SUMMON_STAND -> {
					StandPower standPower = StandPower.get(player);
					if (standPower.hasPower()) {
						StandType standType = standPower.getPowerType();
						standType.onUserSummonCommand(player, standPower);
					}
				}
				case STAND_LEAP -> onStandLeap(player);
				case PLAYER_POWER_LEAP -> onPlayerPowerLeap(player);
				case OPEN_CLOTHES -> {
					PlayerClothesMenu.openOnButtonClick((ServerPlayer) player);
				}
				case STAND_CANCEL_ACTION -> {
					StandPower standPower = StandPower.get(player);
					if (standPower != null && standPower.hasPower()) {
						standPower.getPowerType().onUserCancelCommand(player, standPower);
					}
				}
			}
		}

	}

	public enum PacketType {
		SUMMON_STAND,
		STAND_LEAP,
		PLAYER_POWER_LEAP,
		OPEN_CLOTHES,
		STAND_CANCEL_ACTION
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
