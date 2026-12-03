package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;

import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.gametest.TimeFlowSyncedBodies.Arena;
import rotp.core.gametest.TimeFlowSyncedBodies.Step;

/**
 * A client moves its own player; the server only checks where it went. So what a time-flow field does to a player's
 * motion has to happen on the client, from the attributes the server syncs, and come out as the server's own travel
 * would: here each course is run once by the server's player in a field and once by the body a client would move,
 * with the same input, and every tick of the two is compared exactly, from 1/40 of normal time to 8 times.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowClientParityGameTests {
	private static final String BATCH = "time_flow_client_parity";
	private static final float[] RATES = { TimeFlowFields.MIN_RATE, 1.0F / 16.0F, 0.125F, 0.25F, 0.5F, 1.0F, 1.5F, 2.0F,
			4.0F, 8.0F };

	private TimeFlowClientParityGameTests() {}

	/** What a course builds, where a body starts on it and what the body is told each tick. */
	private record Course(String name, Consumer<Arena> build, BiConsumer<Player, Arena> start, ObjIntConsumer<Player> steer) {}

	@FunctionalInterface
	private interface RateAt {
		float at(int tick);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientGroundParity(GameTestHelper helper) {
		assertParity(helper, new Course("walking", Arena::floor, TimeFlowClientParityGameTests::onFloor,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("sprint-jumping", Arena::floor, TimeFlowClientParityGameTests::onFloor,
				(body, tick) -> {
					body.setSprinting(true);
					body.zza = 1.0F;
					body.setJumping(tick >= 2);
				}));
		assertParity(helper, new Course("strafing", Arena::floor, TimeFlowClientParityGameTests::onFloor,
				(body, tick) -> {
					body.zza = 1.0F;
					body.xxa = tick % 4 < 2 ? 0.3F : -0.3F;
				}));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientAirParity(GameTestHelper helper) {
		assertParity(helper, new Course("falling from rest", Arena::floor, TimeFlowClientParityGameTests::inTheAir,
				(body, tick) -> {}));
		assertParity(helper, new Course("steering a fall", Arena::floor, TimeFlowClientParityGameTests::inTheAir,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("falling slowly", Arena::floor, (body, arena) -> {
			inTheAir(body, arena);
			body.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 600));
		}, (body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("levitating", Arena::floor, (body, arena) -> {
			onFloor(body, arena);
			body.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 600, 1));
		}, (body, tick) -> body.zza = 1.0F));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientWaterParity(GameTestHelper helper) {
		Consumer<Arena> pool = arena -> arena.floor().fill(Blocks.WATER, 5);
		assertParity(helper, new Course("wading under water", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("sinking in water", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> {}));
		assertParity(helper, new Course("rising in water", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> body.setJumping(true)));
		assertParity(helper, new Course("swimming down", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> swim(body, 30.0F)));
		assertParity(helper, new Course("swimming up", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> swim(body, -30.0F)));
		assertParity(helper, new Course("wading with full water movement efficiency", pool, (body, arena) -> {
			onFloor(body, arena);
			// The depth-strider blend reads the walking speed, which already carries the field's rate.
			body.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY).setBaseValue(1.0);
		}, (body, tick) -> body.zza = 1.0F));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientLavaParity(GameTestHelper helper) {
		Consumer<Arena> pool = arena -> arena.floor().fill(Blocks.LAVA, 4);
		assertParity(helper, new Course("wading in lava", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("sinking in lava", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> {}));
		assertParity(helper, new Course("rising in lava", pool, TimeFlowClientParityGameTests::submerged,
				(body, tick) -> {
					body.zza = 1.0F;
					body.setJumping(true);
				}));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientLadderParity(GameTestHelper helper) {
		Consumer<Arena> ladder = arena -> {
			arena.floor();
			for (int y = 0; y < 18; y++) {
				arena.set(0, y, 1, Blocks.STONE.defaultBlockState());
				arena.set(0, y, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
			}
		};
		assertParity(helper, new Course("climbing a ladder", ladder, TimeFlowClientParityGameTests::onFloor,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("jumping up a ladder", ladder, TimeFlowClientParityGameTests::onFloor,
				(body, tick) -> body.setJumping(true)));
		assertParity(helper, new Course("sliding down a ladder", ladder, (body, arena) -> {
			body.moveTo(arena.start().x, arena.start().y + 8.0, arena.start().z, 0.0F, 0.0F);
			body.setOnGround(false);
		}, (body, tick) -> {}));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientPowderSnowParity(GameTestHelper helper) {
		Consumer<Arena> drift = arena -> arena.floor().fill(Blocks.POWDER_SNOW, 5);
		assertParity(helper, new Course("sinking in powder snow", drift, TimeFlowClientParityGameTests::buried,
				(body, tick) -> body.zza = 1.0F));
		assertParity(helper, new Course("climbing powder snow in leather boots", drift, (body, arena) -> {
			buried(body, arena);
			body.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
		}, (body, tick) -> body.setJumping(true)));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientCobwebParity(GameTestHelper helper) {
		Consumer<Arena> webs = arena -> arena.floor().fill(Blocks.COBWEB, 4);
		// At 1/40 a web's sink of one tick is under vanilla's smallest step: the field's own threshold lets it through.
		assertParity(helper, new Course("sinking in a cobweb", webs, TimeFlowClientParityGameTests::buried,
				(body, tick) -> {}));
		assertParity(helper, new Course("pushing through a cobweb", webs, TimeFlowClientParityGameTests::buried,
				(body, tick) -> body.zza = 1.0F));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientBubbleColumnParity(GameTestHelper helper) {
		assertParity(helper, bubbleColumn("rising in a bubble column", false));
		assertParity(helper, bubbleColumn("sinking in a bubble column", true));
		helper.succeed();
	}

	private static Course bubbleColumn(String name, boolean dragDown) {
		return new Course(name, arena -> arena.floor().fill(
				Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, dragDown), 8),
				TimeFlowClientParityGameTests::submerged, (body, tick) -> {});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void timeFlowClientFollowsRateChangesInTheSameTick(GameTestHelper helper) {
		// A field appears, turns over and goes while the player runs, jumps and swims.
		float[] rates = { 1.0F, 1.0F, 4.0F, 4.0F, 4.0F, 4.0F, 0.25F, 0.25F, 0.25F, 0.25F, 0.25F, 1.0F, 1.0F, 8.0F, 8.0F, 8.0F,
				TimeFlowFields.MIN_RATE, TimeFlowFields.MIN_RATE, TimeFlowFields.MIN_RATE, 2.0F, 2.0F, 1.0F, 1.0F };
		RateAt schedule = tick -> rates[tick];
		try (Arena arena = new Arena(helper)) {
			arena.floor();
			assertParity(helper, "sprint-jumping through changing rates", arena, new Course("", a -> {},
					TimeFlowClientParityGameTests::onFloor, (body, tick) -> {
						body.setSprinting(true);
						body.zza = 1.0F;
						body.setJumping(tick % 6 < 3);
					}), schedule, rates.length);
		}
		try (Arena arena = new Arena(helper)) {
			arena.floor().fill(Blocks.WATER, 5);
			assertParity(helper, "swimming through changing rates", arena, new Course("", a -> {},
					TimeFlowClientParityGameTests::submerged, (body, tick) -> swim(body, tick % 8 < 4 ? 25.0F : -25.0F)),
					schedule, rates.length);
		}
		helper.succeed();
	}

	private static void onFloor(Player body, Arena arena) {
		Vec3 start = arena.start();
		body.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);
		body.setOnGround(true);
	}

	private static void inTheAir(Player body, Arena arena) {
		Vec3 start = arena.start();
		body.moveTo(start.x, start.y + 3.2, start.z, 0.0F, 0.0F);
		body.setOnGround(false);
	}

	// Feet a block above the floor: the eyes are under the surface of a fluid four blocks deep or more.
	private static void submerged(Player body, Arena arena) {
		Vec3 start = arena.start();
		body.moveTo(start.x, start.y + 1.0, start.z, 0.0F, 0.0F);
		body.setOnGround(false);
	}

	private static void buried(Player body, Arena arena) {
		Vec3 start = arena.start();
		body.moveTo(start.x, start.y + 2.4, start.z, 0.0F, 0.0F);
		body.setOnGround(false);
	}

	private static void swim(Player body, float pitch) {
		body.setSprinting(true);
		body.setXRot(pitch);
		body.zza = 1.0F;
	}

	private static void assertParity(GameTestHelper helper, Course course) {
		try (Arena arena = new Arena(helper)) {
			course.build().accept(arena);
			List<Step> plain = null;
			List<Step> halved = null;
			for (float rate : RATES) {
				// The faster rates cover the same ground in fewer ticks: the corridor is 28 blocks long.
				int ticks = rate >= 4.0F ? 6 : rate > 1.0F ? 10 : 14;
				List<Step> steps = assertParity(helper, course.name() + " at " + rate, arena, course, tick -> rate, ticks);
				if (rate == 1.0F) {
					plain = steps;
					helper.assertTrue(!steps.getLast().position().equals(steps.getFirst().position()),
							"Fixture: nothing moved while " + course.name());
				}
				else if (rate == 0.5F) {
					halved = steps;
				}
			}
			// The field must have been at work, or equal bodies prove nothing.
			helper.assertTrue(plain != null && halved != null && !halved.equals(plain),
					"Fixture: the field changed nothing while " + course.name());
		}
	}

	/** Runs the course with the server's player, then with the client's body on the server's packets. */
	private static List<Step> assertParity(GameTestHelper helper, String label, Arena arena, Course course, RateAt rates,
			int ticks) {
		try (TimeFlowSyncedBodies bodies = new TimeFlowSyncedBodies(helper, arena.start())) {
			List<Step> expected = new ArrayList<>(ticks);
			List<List<Packet<?>>> wire = new ArrayList<>(ticks);
			course.start().accept(bodies.server, arena);
			for (int tick = 0; tick < ticks; tick++) {
				bodies.setRate(rates.at(tick));
				course.steer().accept(bodies.server, tick);
				bodies.tickServer();
				wire.add(bodies.drain());
				expected.add(Step.of(bodies.server));
			}

			// Out of the way: a player in the corridor would be pushed by the next one.
			bodies.server.setPos(arena.start().add(0.0, 60.0, 0.0));
			course.start().accept(bodies.twin, arena);
			for (int tick = 0; tick < ticks; tick++) {
				course.steer().accept(bodies.twin, tick);
				bodies.deliver(wire.get(tick));
				bodies.twin.tick();
				Step actual = Step.of(bodies.twin);
				if (!actual.equals(expected.get(tick))) {
					helper.fail("The client's body left the server's while " + label + ", in tick " + tick + ": server "
							+ expected.get(tick) + ", client " + actual);
				}
			}
			return expected;
		}
	}
}
