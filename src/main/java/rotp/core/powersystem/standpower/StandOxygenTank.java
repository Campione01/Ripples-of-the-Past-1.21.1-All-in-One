package rotp.core.powersystem.standpower;

import java.util.OptionalInt;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.StandOxygenTankPacket;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A user's oxygen reserve from a Stand registered in {@link StandOxygenTanks} (the owner, R773; the design follows
 * Roundabout's The World oxygen tank, the code is this port's own). While such a Stand is out in full, its user breathes
 * from the reserve under water before his own air, as much as vanilla would take from him (LivingBreatheEvent's amount,
 * so Respiration and oxygen bonuses keep their chance); the reserve also gives his own air back, 4 a tick, while that is
 * not full; and it refills 4 a tick while his air is full and his eyes are out of the water (a bubble column counts as
 * out). Every summon starts it full. Its size is the server's standOxygenTankTicks, 0 turning it off. Nothing is saved.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class StandOxygenTank {
	public static final int GIVE_PER_TICK = 4;
	public static final int REFILL_PER_TICK = 4;

	private int air;
	// 0: no reserve now (no registered Stand out, or the setting is 0)
	private int max;
	private int color;
	@Nullable private SummonedStand filledFor;
	private int sentAir = -1;
	private int sentMax = -1;
	private int sentColor = -1;

	public int air() {
		return air;
	}

	public int max() {
		return max;
	}

	/** The RGB of the bubbles, while active. */
	public int color() {
		return color;
	}

	public boolean isActive() {
		return max > 0;
	}

	/** The server's value on its user's client. */
	public void applySynced(int air, int max, int color) {
		this.max = Math.max(max, 0);
		this.air = Math.clamp(air, 0, this.max);
		this.color = color;
	}

	/** For game tests: the reserve as a fixture needs it, while it is active. */
	public void setAirForTest(int air) {
		this.air = Math.clamp(air, 0, max);
	}

	/** The registered colour of the Stand the user has out in full, if it holds a reserve. */
	public static OptionalInt outStandColor(@Nullable StandPower power) {
		StandType type = power != null ? power.getPowerType() : null;
		if (type == null) {
			return OptionalInt.empty();
		}
		OptionalInt color = StandOxygenTanks.bubbleColor(type.getId());
		if (color.isEmpty()) {
			return color;
		}
		StandEntity stand = power.getSummonedStandEntity();
		return stand != null && !stand.isArmsOnlyMode() ? color : OptionalInt.empty();
	}

	public static int configuredTicks() {
		return Math.max(JojoModConfig.getCommonConfigInstance(false).standOxygenTankTicks.get(), 0);
	}

	/** Whether the user's eyes are in water other than a bubble column. */
	public static boolean eyesUnderWater(LivingEntity user) {
		return user.isEyeInFluid(FluidTags.WATER) && !user.level()
				.getBlockState(BlockPos.containing(user.getX(), user.getEyeY(), user.getZ())).is(Blocks.BUBBLE_COLUMN);
	}

	@SubscribeEvent
	public static void onBreathe(LivingBreatheEvent event) {
		LivingEntity user = event.getEntity();
		StandPower power = StandPower.get(user);
		if (power == null) {
			return;
		}
		StandOxygenTank tank = power.getStandOxygenTank();
		if (user.level().isClientSide()) {
			// the user's own client keeps what the server keeps from his air, so his bubbles do not run ahead
			if (tank.isActive() && tank.air > 0 && !event.canBreathe() && eyesUnderWater(user)) {
				event.setConsumeAirAmount(0);
			}
			return;
		}
		tank.serverBreathe(event, user, power);
		tank.sync(user);
	}

	private void serverBreathe(LivingBreatheEvent event, LivingEntity user, StandPower power) {
		int size = configuredTicks();
		OptionalInt outColor = size > 0 ? outStandColor(power) : OptionalInt.empty();
		if (outColor.isEmpty()) {
			max = 0;
			air = 0;
			color = 0;
			filledFor = null;
			return;
		}
		SummonedStand summoned = power.getSummonedStand();
		if (filledFor != summoned) {
			filledFor = summoned;
			air = size;
		}
		max = size;
		air = Math.min(air, max);
		color = outColor.getAsInt();

		int userAir = user.getAirSupply();
		int userMax = user.getMaxAirSupply();
		boolean underWater = eyesUnderWater(user);
		if (!event.canBreathe() && underWater && air > 0) {
			air = Math.max(air - event.getConsumeAirAmount(), 0);
			event.setConsumeAirAmount(0);
		}
		if (air > 0 && userAir < userMax) {
			int given = Math.min(GIVE_PER_TICK, Math.min(air, userMax - userAir));
			user.setAirSupply(userAir + given);
			air -= given;
		}
		else if (userAir >= userMax && !underWater) {
			air = Math.min(air + REFILL_PER_TICK, max);
		}
	}

	private void sync(LivingEntity user) {
		if (user instanceof ServerPlayer player && (air != sentAir || max != sentMax || color != sentColor)) {
			sentAir = air;
			sentMax = max;
			sentColor = color;
			PacketDistributor.sendToPlayer(player, new StandOxygenTankPacket(air, max, color));
		}
	}
}
