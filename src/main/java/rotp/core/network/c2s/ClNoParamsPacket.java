package rotp.core.network.c2s;

import java.util.Map;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.PacketsRegister;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.client.input.LeapChoice;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.impl.powers.hamon.entity.LeavesGliderEntity;
import rotp.core.mechanics.clothes.container.PlayerClothesMenu;
import rotp.core.mechanics.standarrow.ArrowStandCount;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.EnumUtil;
import rotp.core.util.mod.IPlayerLeap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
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
		if (TimeStopRestrictions.isHeldByAbsoluteStop(player)) return false;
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
		takeOffEffects(player, leapStrength);
		leapUndrivenVehicle(player, leapStrength);
		return true;
	}

	/**
	 * The same for the powers beside the Stand, of which the one leaps, pays and cools down that the client leapt with
	 * ({@link PlayerPower#leapingPower}); checked on the ground where the client leapt: the vehicle when riding.
	 */
	@ApiStatus.Internal
	public static boolean onPlayerPowerLeap(Player player) {
		PlayerPower playerPower = PlayerPower.get(player);
		boolean leapAccepted = false;
		Entity vehicle = player.getVehicle();
		// the client's rule; a rider's own onGround is never updated on the server
		boolean glider = vehicle instanceof LeavesGliderEntity;
		boolean onGround = vehicle != null
				? LeapChoice.onGround(false, vehicle.onGround(), vehicle instanceof RoadRollerEntity, glider,
						glider && ((LeavesGliderEntity) vehicle).isWithinOneBlockOfGround())
				: player.onGround();
		boolean validLeapState = player.isAlive() && !player.isSpectator() && !TimeStopRestrictions.isHeldByAbsoluteStop(player)
				&& !player.isFallFlying() && onGround;
		PlayerPower leapingPower = playerPower != null ? playerPower.leapingPower() : null;
		if (validLeapState && leapingPower != null && leapingPower.canLeap()) {
			float leapStrength = leapingPower.leapStrength();
			if (leapStrength > 0) {
				player.setShiftKeyDown(false);
				player.hasImpulse = true;
				leapingPower.onLeap();
				IPlayerLeap.onLeapFixWrongMovement(player);
				takeOffEffects(player, leapStrength);
				leapUndrivenVehicle(player, leapStrength);
				leapAccepted = true;
			}
		}
		if (!leapAccepted && playerPower != null) {
			playerPower.syncLeapCooldown();
		}
		return leapAccepted;
	}

	/**
	 * 1.16 ClOnLeapPacket: dust off the block the leap pushes from, more for a stronger leap, and the block's break sound
	 * for those around (Player.playSound leaves the leaper out).
	 */
	private static void takeOffEffects(Player player, float leapStrength) {
		BlockPos posOn = player.getOnPosLegacy();
		if (!(player.level() instanceof ServerLevel level) || level.isEmptyBlock(posOn)) {
			return;
		}
		BlockState blockState = level.getBlockState(posOn);
		int particlesCount = (int) (150.0F * Math.min(0.2F + leapStrength / 3.0F, 2.5F));
		if (!blockState.addLandingEffects(level, posOn, blockState, player, particlesCount)) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, blockState).setPos(posOn),
					player.getX(), player.getY(), player.getZ(), particlesCount, 0.0D, 0.0D, 0.0D, 0.15D);
		}
		if (!player.isSilent()) {
			SoundType soundType = blockState.getSoundType(level, posOn, player);
			player.playSound(soundType.getBreakSound(),
					soundType.getVolume() * 0.25F * leapStrength, soundType.getPitch() * 0.75F);
		}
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
			if (payload.packetType == PacketType.ARMS_MODE_ENDED) {
				// nothing its player does, but how their bar is now
				StandPower standPower = StandPower.get(player);
				if (standPower != null) {
					standPower.onArmsModeEnded();
				}
				return;
			}
			if (payload.packetType == PacketType.ASK_ARROW_STAND_COUNT) {
				if (player instanceof ServerPlayer serverPlayer) {
					ArrowStandCount.answer(serverPlayer);
				}
				return;
			}
			if (EntityTimeRates.isPersonallyFrozen(player)) return;
			switch (payload.packetType) {
				case ARMS_MODE_ENDED, ASK_ARROW_STAND_COUNT -> {}
				case SUMMON_STAND, STAND_CANCEL_ACTION -> {
					// Both commands can recall an idle Stand.
					if (TimeStopRestrictions.blocksStandInput(player)) return;
					StandPower standPower = StandPower.get(player);
					if (standPower != null && standPower.hasPower()) {
						StandType standType = standPower.getPowerType();
						if (payload.packetType == PacketType.SUMMON_STAND) {
							standType.onUserSummonCommand(player, standPower);
						}
						else {
							standType.onUserCancelCommand(player, standPower);
						}
					}
					else if (payload.packetType == PacketType.SUMMON_STAND) {
						player.displayClientMessage(noStandMessage(standPower), true);
					}
				}
				case ARMS_MODE_ENTERED -> {
					if (TimeStopRestrictions.blocksStandInput(player)) return;
					StandPower standPower = StandPower.get(player);
					if (standPower != null && standPower.canUsePower() && standPower.getPowerType() instanceof EntityStandType standType) {
						standType.onArmsModeEntered(player, standPower);
					}
				}
				case STAND_LEAP -> onStandLeap(player);
				case PLAYER_POWER_LEAP -> onPlayerPowerLeap(player);
				case OPEN_CLOTHES -> {
					PlayerClothesMenu.openOnButtonClick((ServerPlayer) player);
				}
			}
		}

		/** 1.16 StandPower.toggleSummon: a power read with a Stand that is not installed keeps its id, and the answer names it. */
		private static Component noStandMessage(@Nullable StandPower standPower) {
			if (standPower == null || standPower.getStandInstance().isEmpty()) {
				return Component.translatable("jojo.chat.message.no_stand");
			}
			ResourceLocation missing = standPower.getStandInstance().get().getStandId();
			return Component.translatable(missing.getNamespace().equals(JojoMod.MOD_ID)
					? "jojo.chat.message.no_stand.mod_version" : "jojo.chat.message.no_stand.addon", missing.toString());
		}

	}

	public enum PacketType {
		SUMMON_STAND,
		STAND_LEAP,
		PLAYER_POWER_LEAP,
		OPEN_CLOTHES,
		STAND_CANCEL_ACTION,
		/** The arms' mode, which the client alone keeps, is over ({@link StandPower#onArmsModeEnded}). */
		ARMS_MODE_ENDED,
		/** The player looks at an Arrow's tooltip ({@link ArrowStandCount}). */
		ASK_ARROW_STAND_COUNT,
		/** The player has entered the arms' mode, not with the whole Stand out ({@link EntityStandType#onArmsModeEntered}). */
		ARMS_MODE_ENTERED
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
