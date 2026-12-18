package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.entity.LeavesGliderEntity;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Player feedback B9 and B10 (12-15): a leap set LivingEntity.jumping, which nothing clears on a ridden mount (it hopped
 * forever) or on a server player (he jumped on every landing, costing hunger and counting jumps); the server moved the
 * player itself, which 1.16 never did; and a player-power leap while riding was checked on the rider's stale onGround.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LeapJumpFlagGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String CHOICE = "rotp/core/client/input/LeapChoice";
	private static final String PACKET = "rotp/core/network/c2s/ClNoParamsPacket";

	private LeapJumpFlagGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aLeapNeverSetsTheJumpFlag(GameTestHelper helper) {
		floor(helper);
		ServerPlayer rider = player(helper, "LeapFlagRider", new BlockPos(0, 2, 0));
		ServerPlayer onFoot = player(helper, "LeapFlagOnFoot", new BlockPos(4, 2, 4));
		Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(1, 2, 1));
		Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
		try {
			horse.setTamed(true);
			horse.equipSaddle(new ItemStack(Items.SADDLE), null);
			pig.equipSaddle(new ItemStack(Items.SADDLE), null);
			helper.assertTrue(rider.startRiding(horse, true) && horse.getControllingPassenger() == rider,
					"premise: the player does not ride the saddled horse");
			StandUtil.leap(horse, 1.5F);
			helper.assertFalse(jumping(horse), "a leap set the ridden horse's jump flag: it hops forever");

			rider.stopRiding();
			helper.assertTrue(rider.startRiding(pig, true), "premise: the player does not ride the saddled pig");
			StandUtil.leap(pig, 1.5F);
			helper.assertFalse(jumping(pig), "a leap set the ridden pig's jump flag: it hops forever");

			StandUtil.leap(onFoot, 1.5F);
			helper.assertFalse(jumping(onFoot), "a leap set the server player's jump flag: he jumps on every landing");
		}
		finally {
			rider.stopRiding();
			horse.discard();
			pig.discard();
			rider.discard();
			onFoot.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandLeapNeverMakesTheServerPlayerJump(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = player(helper, "LeapFlagStand", new BlockPos(2, 2, 2));
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		StandPower power = null;
		try {
			helper.assertTrue(type != null, "Missing registered Star Platinum");
			power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give the player Star Platinum");
			power.setResolveLevel(power.getMaxResolveLevel());
			helper.assertTrue(type.summon(player, power), "Could not summon Star Platinum");
			for (int tick = 0; tick < 5 && !player.onGround(); tick++) {
				player.doTick();
			}
			helper.assertTrue(player.onGround(), "premise: the player does not stand on the floor");
			// full health, so natural regeneration adds no exhaustion of its own
			player.setHealth(player.getMaxHealth());
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(power.canLeap(), "premise: Star Platinum cannot leap (unlocked " + power.isLeapUnlocked()
					+ ", cooldown " + power.getLeapCooldown() + ", strength " + power.leapStrength() + ", action "
					+ (stand != null ? stand.getCurStandAction() : "no Stand") + ")");

			Stat<ResourceLocation> jumpStat = Stats.CUSTOM.get(Stats.JUMP);
			int jumps = player.getStats().getValue(jumpStat);
			float exhaustion = player.getFoodData().getExhaustionLevel();
			Vec3 motion = player.getDeltaMovement();
			helper.assertTrue(ClNoParamsPacket.onStandLeap(player), "the server refused the Stand leap");
			helper.assertTrue(player.getDeltaMovement().equals(motion),
					"the server moved the player: 1.16 left his motion to his client");
			helper.assertFalse(jumping(player), "the Stand leap set the server player's jump flag");
			for (int tick = 0; tick < 30; tick++) {
				player.doTick();
			}
			int jumpsAfter = player.getStats().getValue(jumpStat);
			float exhaustionAfter = player.getFoodData().getExhaustionLevel();
			helper.assertTrue(jumpsAfter == jumps && exhaustionAfter == exhaustion,
					"the server player kept jumping after the leap: jumps " + jumps + " -> " + jumpsAfter
							+ ", exhaustion " + exhaustion + " -> " + exhaustionAfter);
		}
		finally {
			if (power != null && power.isSummoned() && type != null) {
				type.forceUnsummon(player, power);
			}
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPlayerPowerLeapWhileRidingIsCheckedOnTheMount(GameTestHelper helper) {
		floor(helper);
		ServerPlayer rider = player(helper, "LeapFlagPillarMan", new BlockPos(0, 2, 0));
		Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(2, 2, 2));
		try {
			horse.setTamed(true);
			horse.equipSaddle(new ItemStack(Items.SADDLE), null);
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(rider);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			helper.assertTrue(power.canLeap() && power.leapStrength() > 0, "premise: a new Pillar Man cannot leap");
			helper.assertTrue(rider.startRiding(horse, true) && horse.getControllingPassenger() == rider,
					"premise: the Pillar Man does not drive the saddled horse");
			// as the server moves a driven mount from its driver's vehicle-move packet
			horse.move(MoverType.PLAYER, new Vec3(0.0D, -0.1D, 0.0D));
			helper.assertTrue(horse.onGround() && !rider.onGround(),
					"premise: the horse is not on the floor, or the rider's own onGround is on");
			Vec3 riderMotion = rider.getDeltaMovement();
			Vec3 horseMotion = horse.getDeltaMovement();
			helper.assertTrue(ClNoParamsPacket.onPlayerPowerLeap(rider),
					"the server refused the leap of a driven horse on the ground: it checked the rider's own onGround");
			helper.assertTrue(power.getLeapCooldown() > 0, "the accepted leap started no cooldown");
			helper.assertTrue(rider.getDeltaMovement().equals(riderMotion) && horse.getDeltaMovement().equals(horseMotion),
					"the server moved the rider or the horse he drives: his client leaps them");
			helper.assertFalse(jumping(horse) || jumping(rider), "the leap set a jump flag");
		}
		finally {
			rider.stopRiding();
			horse.discard();
			rider.discard();
		}
		helper.succeed();
	}

	/*
	 * R775: the client leaps a Leaves Glider within a block of the ground (LeapChoice.onGround, 1.16's rule), and a
	 * ridden glider lands only to throw its riders off; the server asked for the glider's onGround and refused every
	 * such leap, so its cost was never paid while the client moved the glider anyway.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPlayerPowerLeapFromAGliderNearTheGroundIsTakenAsTheClientMadeIt(GameTestHelper helper) {
		floor(helper);
		ServerPlayer rider = player(helper, "LeapGliderPillarMan", new BlockPos(2, 2, 2));
		LeavesGliderEntity glider = new LeavesGliderEntity(helper.getLevel());
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(rider);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			helper.assertTrue(power.canLeap() && power.leapStrength() > 0, "premise: a new Pillar Man cannot leap");
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			glider.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
			glider.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(glider), "fixture: could not add the glider");
			helper.assertTrue(rider.startRiding(glider, true) && glider.getControllingPassenger() == rider,
					"premise: the Pillar Man does not ride the glider");
			glider.setPos(at.x, at.y + 3.0D, at.z);
			helper.assertFalse(ClNoParamsPacket.onPlayerPowerLeap(rider), "the server took a leap from a glider three blocks up");
			glider.setPos(at.x, at.y + 0.5D, at.z);
			helper.assertTrue(!glider.onGround() && glider.isWithinOneBlockOfGround(),
					"premise: the glider is not hovering half a block above the floor");
			helper.assertTrue(ClNoParamsPacket.onPlayerPowerLeap(rider),
					"the server refused the leap the client made from a glider half a block above the ground");
			helper.assertTrue(power.getLeapCooldown() > 0, "the accepted leap started no cooldown");
		}
		finally {
			rider.stopRiding();
			glider.discard();
			rider.discard();
		}
		helper.succeed();
	}

	// the client-only leap input and icon pinned from their bytecode, as HudIndicatorsGameTests reads PowerHud
	@GameTest(template = "empty")
	public static void theLeapGoesByTheOpenBar(GameTestHelper helper) {
		Set<String> input = HudIndicatorsGameTests.codeRefs(helper, INPUT, "handleStandLeapInput");
		helper.assertTrue(HudIndicatorsGameTests.calls(input, INPUT + ".leapBar(")
				&& HudIndicatorsGameTests.calls(input, CHOICE + ".pick("),
				"the leap input no longer picks the power by the open bar (LeapChoice.pick)");
		helper.assertTrue(HudIndicatorsGameTests.calls(input, CHOICE + ".triggers(")
				&& HudIndicatorsGameTests.calls(input, INPUT + ".leapOnGround("),
				"the leap input no longer goes by LeapChoice.triggers and leapOnGround");
		helper.assertTrue(HudIndicatorsGameTests.calls(input, CHOICE + "$JumpLatch.swallow(")
				&& HudIndicatorsGameTests.calls(input, CHOICE + "$JumpLatch.onLeap("),
				"a ridden leap no longer holds off the jump key it was made with");
		helper.assertTrue(HudIndicatorsGameTests.calls(HudIndicatorsGameTests.codeRefs(helper, INPUT, "leapOnGround"),
				CHOICE + ".onGround("), "leapOnGround no longer follows LeapChoice.onGround");
		String hud = "rotp/core/client/ui/hud_power/PowerHud$Leap";
		Set<String> icon = HudIndicatorsGameTests.codeRefs(helper, hud, "getLeapState");
		helper.assertTrue(HudIndicatorsGameTests.calls(icon, INPUT + ".leapBar(")
				&& HudIndicatorsGameTests.calls(icon, CHOICE + ".pick("), "the leap icon no longer shows the open bar's leap");
		helper.assertTrue(HudIndicatorsGameTests.calls(HudIndicatorsGameTests.codeRefs(helper, hud, "canLeapNow"),
				INPUT + ".leapOnGround("), "the leap icon's ground check differs from the leap input's");
		Set<String> handle = HudIndicatorsGameTests.codeRefs(helper, PACKET + "$Handler", "handle");
		helper.assertTrue(HudIndicatorsGameTests.calls(handle, PACKET + ".onStandLeap(")
				&& HudIndicatorsGameTests.calls(handle, PACKET + ".onPlayerPowerLeap("),
				"the leap packets no longer go through onStandLeap and onPlayerPowerLeap");
		helper.succeed();
	}

	private static boolean jumping(LivingEntity entity) {
		try {
			Field field = LivingEntity.class.getDeclaredField("jumping");
			field.setAccessible(true);
			return field.getBoolean(entity);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Cannot read LivingEntity.jumping", e);
		}
	}

	static void floor(GameTestHelper helper) {
		for (int x = 0; x <= 4; x++) {
			for (int z = 0; z <= 4; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}

	// a real server player (its stats count), in the level, whose packets go nowhere
	private static ServerPlayer player(GameTestHelper helper, String name, BlockPos at) {
		return player(helper, name, at, packet -> {});
	}

	// the same, its packets handed to sent
	static ServerPlayer player(GameTestHelper helper, String name, BlockPos at, Consumer<Packet<?>> sent) {
		ServerLevel level = helper.getLevel();
		GameProfile profile = new GameProfile(UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
				CommonListenerCookie.createInitial(profile, false)) {
			@Override
			public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
				sent.accept(packet);
			}
		};
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		helper.assertTrue(level.addFreshEntity(player), "Could not add " + name);
		return player;
	}
}
