package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 ClOnLeapPacket kicked up the block a leap pushed off from, more for a stronger leap, and played the block's break
 * sound to those around; the port had dropped both.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LeapTakeOffGameTests {
	private LeapTakeOffGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandLeapKicksUpTheBlockItLeapsFrom(GameTestHelper helper) {
		LeapJumpFlagGameTests.floor(helper);
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = LeapJumpFlagGameTests.player(helper, "TakeOffStand", new BlockPos(2, 2, 2), sent::add);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = null;
		try {
			power = starPlatinum(helper, player, type);
			settle(helper, player);
			readyToLeap(helper, player, power);
			float strength = power.leapStrength();
			TakeOff takeOff = new TakeOff(helper, player, sent);
			try {
				helper.assertTrue(ClNoParamsPacket.onStandLeap(player), "the server refused the Stand leap");
			}
			finally {
				takeOff.stop();
			}
			takeOff.expectDust(new BlockPos(2, 1, 2), strength);
			takeOff.expectSound(strength);
		}
		finally {
			if (power != null && power.isSummoned()) {
				type.forceUnsummon(player, power);
			}
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPillarManLeapKicksUpDustAndASilentOneMakesNoSound(GameTestHelper helper) {
		LeapJumpFlagGameTests.floor(helper);
		List<Packet<?>> loudSent = new ArrayList<>();
		List<Packet<?>> quietSent = new ArrayList<>();
		// both clear of the barriers the test frame rings its one-block template with, up to y 2
		ServerPlayer loud = LeapJumpFlagGameTests.player(helper, "TakeOffPillarMan", new BlockPos(2, 2, 0), loudSent::add);
		ServerPlayer quiet = LeapJumpFlagGameTests.player(helper, "TakeOffQuiet", new BlockPos(4, 2, 4), quietSent::add);
		try {
			PlayerPower loudPower = pillarMan(helper, loud);
			PlayerPower quietPower = pillarMan(helper, quiet);
			quiet.setSilent(true);
			settle(helper, loud);
			settle(helper, quiet);

			float strength = loudPower.leapStrength();
			TakeOff takeOff = new TakeOff(helper, loud, loudSent);
			try {
				helper.assertTrue(ClNoParamsPacket.onPlayerPowerLeap(loud), "the server refused the Pillar Man's leap");
			}
			finally {
				takeOff.stop();
			}
			takeOff.expectDust(new BlockPos(2, 1, 0), strength);
			takeOff.expectSound(strength);

			strength = quietPower.leapStrength();
			takeOff = new TakeOff(helper, quiet, quietSent);
			try {
				helper.assertTrue(ClNoParamsPacket.onPlayerPowerLeap(quiet), "the server refused the silent Pillar Man's leap");
			}
			finally {
				takeOff.stop();
			}
			takeOff.expectDust(new BlockPos(4, 1, 4), strength);
			helper.assertTrue(takeOff.heard.isEmpty(), "a silent leaper still made the block's break sound");
		}
		finally {
			loud.discard();
			quiet.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandLeapInTheAirKicksUpNothing(GameTestHelper helper) {
		LeapJumpFlagGameTests.floor(helper);
		List<Packet<?>> sent = new ArrayList<>();
		ServerPlayer player = LeapJumpFlagGameTests.player(helper, "TakeOffAir", new BlockPos(2, 4, 2), sent::add);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = null;
		try {
			// held where he is while the Stand gets ready: two blocks of air under his feet
			player.setNoGravity(true);
			power = starPlatinum(helper, player, type);
			readyToLeap(helper, player, power);
			helper.assertFalse(player.onGround(), "premise: the player is not in the air");
			TakeOff takeOff = new TakeOff(helper, player, sent);
			try {
				helper.assertTrue(ClNoParamsPacket.onStandLeap(player), "the server refused the Stand leap in the air");
			}
			finally {
				takeOff.stop();
			}
			helper.assertTrue(takeOff.dust().isEmpty() && takeOff.heard.isEmpty(),
					"a leap in the air kicked up dust or made a sound: " + takeOff.dust().size() + " particle packets, "
							+ takeOff.heard.size() + " sounds");
		}
		finally {
			if (power != null && power.isSummoned()) {
				type.forceUnsummon(player, power);
			}
			player.discard();
		}
		helper.succeed();
	}

	private static StandPower starPlatinum(GameTestHelper helper, ServerPlayer player, StandType type) {
		helper.assertTrue(type != null, "Missing registered Star Platinum");
		StandPower power = PowerClass.STAND.attachGet(player);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Could not give the player Star Platinum");
		power.setResolveLevel(power.getMaxResolveLevel());
		helper.assertTrue(type.summon(player, power), "Could not summon Star Platinum");
		return power;
	}

	private static void readyToLeap(GameTestHelper helper, ServerPlayer player, StandPower power) {
		for (int tick = 0; tick < 5 && !power.canLeap(); tick++) {
			player.doTick();
		}
		helper.assertTrue(power.canLeap() && power.leapStrength() > 0, "premise: Star Platinum cannot leap");
	}

	private static PlayerPower pillarMan(GameTestHelper helper, ServerPlayer player) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
		power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
		helper.assertTrue(power.canLeap() && power.leapStrength() > 0, "premise: a new Pillar Man cannot leap");
		return power;
	}

	private static void settle(GameTestHelper helper, ServerPlayer player) {
		for (int tick = 0; tick < 5 && !player.onGround(); tick++) {
			player.doTick();
		}
		helper.assertTrue(player.onGround(), "premise: " + player.getGameProfile().getName() + " does not stand on the floor");
	}

	/** What one leap sent from the leaper's place: the particles his client got and the sounds played there. */
	private static final class TakeOff {
		private final GameTestHelper helper;
		private final ServerPlayer player;
		private final List<Packet<?>> sent;
		private final Vec3 at;
		final List<PlayLevelSoundEvent.AtPosition> heard = new ArrayList<>();
		private final Consumer<PlayLevelSoundEvent.AtPosition> listener;

		TakeOff(GameTestHelper helper, ServerPlayer player, List<Packet<?>> sent) {
			this.helper = helper;
			this.player = player;
			this.sent = sent;
			this.at = player.position();
			sent.clear();
			listener = event -> {
				if (event.getLevel() == helper.getLevel() && event.getPosition().distanceToSqr(at) < 1.0E-6) {
					heard.add(event);
				}
			};
			NeoForge.EVENT_BUS.addListener(listener);
		}

		void stop() {
			NeoForge.EVENT_BUS.unregister(listener);
		}

		List<ClientboundLevelParticlesPacket> dust() {
			List<ClientboundLevelParticlesPacket> dust = new ArrayList<>();
			for (Packet<?> packet : sent) {
				if (packet instanceof ClientboundLevelParticlesPacket particles
						&& particles.getParticle().getType() == ParticleTypes.BLOCK
						&& new Vec3(particles.getX(), particles.getY(), particles.getZ()).distanceToSqr(at) < 1.0E-6) {
					dust.add(particles);
				}
			}
			return dust;
		}

		// 1.16: (int) (150 * min(0.2 + strength / 3, 2.5)) particles of the block under the feet, still, at speed 0.15
		void expectDust(BlockPos relativeOn, float strength) {
			List<ClientboundLevelParticlesPacket> dust = dust();
			helper.assertTrue(dust.size() == 1, "the leap from stone sent " + dust.size() + " block particle packets, not one");
			ClientboundLevelParticlesPacket particles = dust.get(0);
			BlockParticleOption option = (BlockParticleOption) particles.getParticle();
			BlockPos on = helper.absolutePos(relativeOn);
			helper.assertTrue(option.getState() == Blocks.STONE.defaultBlockState() && on.equals(option.getPos()),
					"the dust is not of the stone the leap pushed off from: " + option.getState() + " at " + option.getPos());
			int count = (int) (150.0F * Math.min(0.2F + strength / 3.0F, 2.5F));
			helper.assertTrue(particles.getCount() == count, "a leap of strength " + strength + " kicked up "
					+ particles.getCount() + " particles, 1.16 " + count);
			helper.assertTrue(particles.getXDist() == 0.0F && particles.getYDist() == 0.0F && particles.getZDist() == 0.0F
					&& particles.getMaxSpeed() == 0.15F && !particles.isOverrideLimiter(),
					"the dust does not spread as 1.16's (no offsets, speed 0.15)");
		}

		// 1.16: the block's break sound, a quarter of its volume per unit of strength, at three quarters of its pitch
		void expectSound(float strength) {
			BlockState stone = Blocks.STONE.defaultBlockState();
			SoundType soundType = stone.getSoundType(helper.getLevel(), BlockPos.ZERO, player);
			helper.assertTrue(heard.size() == 1, "the leap from stone made " + heard.size() + " sounds, not one");
			PlayLevelSoundEvent.AtPosition sound = heard.get(0);
			helper.assertTrue(sound.getSound() != null && sound.getSound().value() == soundType.getBreakSound()
					&& sound.getSource() == SoundSource.PLAYERS, "the leap's sound is not the stone's break sound: "
							+ (sound.getSound() != null ? sound.getSound().value().getLocation() : null) + " " + sound.getSource());
			float volume = soundType.getVolume() * 0.25F * strength;
			float pitch = soundType.getPitch() * 0.75F;
			helper.assertTrue(Math.abs(sound.getOriginalVolume() - volume) < 1.0E-5F
					&& Math.abs(sound.getOriginalPitch() - pitch) < 1.0E-5F, "the break sound plays at volume "
							+ sound.getOriginalVolume() + ", pitch " + sound.getOriginalPitch() + "; 1.16 " + volume + ", " + pitch);
		}
	}
}
