package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.TimeFlowCatchUp;
import rotp.core.subsystems.time.TimeFlowCatchUp.Clock;
import rotp.core.subsystems.time.TimeFlowEntitySync;

/**
 * Which ticks a server holds back what is behind its clients in, and what it holds: the ticks it runs back to back
 * after a stall, the places of what the clients move themselves at a rate, and the periodic time. The run itself, a
 * real stall included, is in TimeFlowCrossingGameTests.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowCatchUpGameTests {
	private static final long TICK = 50_000_000L;
	private static final long MS = 1_000_000L;

	private TimeFlowCatchUpGameTests() {}

	@GameTest(template = "empty", batch = "time_flow_catch_up")
	public static void timeFlowCatchUpHoldsOnlyTheTicksAStallLeftBehind(GameTestHelper helper) {
		// On time, and on time again after a pause (an integrated server behind its menu ticks nothing meanwhile).
		Clock clock = new Clock();
		long now = 1_000L * TICK;
		for (int i = 0; i < 20; i++) {
			now += TICK;
			helper.assertTrue(!clock.begin(now, now - 2L * MS, TICK), "A tick on time was held");
		}
		now += 40L * TICK;
		helper.assertTrue(!clock.begin(now, now, TICK), "A server that resumed on time after a pause was taken for one catching up");

		// A tick two ticks after the one before, a tick late: the clients bear that much as they always do.
		long due = now + TICK;
		now += 2L * TICK;
		helper.assertTrue(!clock.begin(now, due, TICK), "A tick one tick late was held");
		now += 2L * MS;
		due += TICK;
		helper.assertTrue(!clock.begin(now, due, TICK), "The tick run back to back after one a tick late was held");

		// A stall of 1.25 seconds: the ticks after it run 2 ms apart, each 48 ms less late, until less than half a
		// tick late.
		due += TICK;
		now = due + 24L * TICK;
		helper.assertTrue(clock.begin(now, due, TICK), "The tick after a stall of 24 ticks was not held");
		helper.assertTrue(clock.takeHeldTimes().isEmpty(), "The held time was let go while the server caught up");
		clock.heldTime("overworld");
		clock.heldTime("nether");
		clock.heldTime("overworld");
		int held = 1;
		while (true) {
			now += 2L * MS;
			due += TICK;
			if (!clock.begin(now, due, TICK)) {
				break;
			}
			held++;
			helper.assertTrue(clock.takeHeldTimes().isEmpty(), "The held time was let go while the server caught up");
		}
		helper.assertTrue(held == 25 && now - due < TICK / 2,
				"After a stall of 24 ticks the server held " + held + " ticks, not the 25 it ran half a tick late or more");
		// A stall of 70 ticks, run back to back in full: within fifteen seconds of the server giving ticks up, it gives
		// up none however far behind it is.
		Clock longStall = new Clock();
		long lateNow = 3_000L * TICK;
		long lateDue = lateNow;
		longStall.begin(lateNow, lateDue, TICK);
		lateDue += TICK;
		lateNow = lateDue + 70L * TICK;
		int longHeld = longStall.begin(lateNow, lateDue, TICK) ? 1 : 0;
		while (true) {
			lateNow += 2L * MS;
			lateDue += TICK;
			if (!longStall.begin(lateNow, lateDue, TICK)) {
				break;
			}
			longHeld++;
		}
		helper.assertTrue(lateNow - lateDue < TICK / 2, "After a stall of 70 ticks the server stopped holding "
				+ (lateNow - lateDue) / TICK + " ticks behind its clients, after " + longHeld + " ticks");
		helper.assertTrue(clock.takeHeldTimes().equals(List.of("overworld", "nether")) && clock.takeHeldTimes().isEmpty(),
				"The periodic time held back was not sent once, at once, when the server was on time again");
		now = due + TICK;
		due += TICK;
		helper.assertTrue(!clock.begin(now, due, TICK), "A tick on time after a catch-up was held");

		// A stall the server never catches up from: forty ticks at most after a short one, twice the ticks it missed
		// after a long one.
		due += TICK;
		now = due + 10L * TICK;
		helper.assertTrue(clock.begin(now, due, TICK), "The tick after a stall of 10 ticks was not held");
		held = 1;
		for (int i = 0; i < 100; i++) {
			now += 60L * MS;
			due += TICK;
			if (clock.begin(now, due, TICK)) {
				held++;
			}
		}
		helper.assertTrue(held == Clock.SHORT_STALL_HOLD, "A server that could not catch up held " + held + " ticks, not "
				+ Clock.SHORT_STALL_HOLD);
		due += 200L * TICK;
		now = due + 70L * TICK;
		helper.assertTrue(clock.begin(now, due, TICK), "The tick after a stall of 70 ticks was not held");
		held = 1;
		for (int i = 0; i < 300; i++) {
			now += 60L * MS;
			due += TICK;
			if (clock.begin(now, due, TICK)) {
				held++;
			}
		}
		helper.assertTrue(held == 70 * Clock.HOLD_PER_MISSED_TICK, "A server that could not catch up from a stall of 70"
				+ " ticks held " + held + " ticks, not " + 70 * Clock.HOLD_PER_MISSED_TICK);

		// Overloaded without a stall: ever later, each tick 60 ms after the one before. And a sprint.
		Clock busy = new Clock();
		now = 2_000L * TICK;
		due = now;
		for (int i = 0; i < 100; i++) {
			now += 60L * MS;
			due += TICK;
			helper.assertTrue(!busy.begin(now, due, TICK), "An overloaded server that never stalled was held, tick " + i);
		}
		Clock sprint = new Clock();
		sprint.begin(now, now, 0L);
		helper.assertTrue(!sprint.begin(now + 30L * TICK, now - 30L * TICK, 0L), "A sprinting server was held");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "time_flow_catch_up")
	public static void timeFlowCatchUpHoldsWhatClientsMoveAtARateAndThePeriodicTime(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 3, 1)));
		ItemEntity paced = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.GOLD_INGOT), 0.0D, 0.0D, 0.0D);
		ItemEntity plain = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.IRON_INGOT), 0.0D, 0.0D, 0.0D);
		ArmorStand followed = EntityType.ARMOR_STAND.create(level);
		helper.assertTrue(followed != null, "Fixture: no armor stand");
		followed.moveTo(at.x, at.y, at.z);
		List<Entity> entities = List.of(paced, plain, followed);
		for (Entity entity : entities) {
			entity.setNoGravity(true);
			helper.assertTrue(level.addFreshEntity(entity), "Fixture: could not add " + entity);
		}
		UUID field = TimeFlowFields.add(level.getServer(), new Field(JojoMod.resLoc("gametest_catch_up"),
				Scope.dimension(level.dimension()), 0.25F, entity -> entity == paced || entity == followed));
		try {
			level.tickNonPassenger(paced);
			level.tickNonPassenger(plain);
			level.tickNonPassenger(followed);
			helper.assertTrue(TimeFlowEntitySync.toldRate(paced) == 0.25F && TimeFlowEntitySync.toldRate(followed) == 0.25F
					&& Float.isNaN(TimeFlowEntitySync.toldRate(plain)), "Fixture: the clients were not told the rates");

			Clock onTime = new Clock();
			onTime.begin(100L * TICK, 100L * TICK, TICK);
			helper.assertTrue(!TimeFlowCatchUp.holdsPlace(paced, onTime) && TimeFlowCatchUp.sendsPeriodicTime(onTime, level)
					&& !TimeFlowCatchUp.holdsPlace(paced, null) && TimeFlowCatchUp.sendsPeriodicTime((Clock) null, level),
					"A server on time held something back");

			Clock catchingUp = new Clock();
			catchingUp.begin(100L * TICK, 100L * TICK, TICK);
			helper.assertTrue(catchingUp.begin(130L * TICK, 101L * TICK, TICK), "Fixture: the clock did not catch up");
			helper.assertTrue(TimeFlowCatchUp.holdsPlace(paced, catchingUp),
					"A server catching up sent the place of an item its clients move themselves at a rate");
			helper.assertTrue(!TimeFlowCatchUp.holdsPlace(plain, catchingUp),
					"A server catching up held the place of an item at no rate, which its clients do not count steps for");
			helper.assertTrue(!TimeFlowCatchUp.holdsPlace(followed, catchingUp),
					"A server catching up held the place of an entity its clients follow, which is never ahead of it");
			helper.assertTrue(TimeFlowEntitySync.anyToldIn(level), "Fixture: no entity of the test's level is told a rate");
			// A level where no client was told a rate for any entity: no client of it counts a step index.
			ServerLevel untold = null;
			for (ServerLevel other : level.getServer().getAllLevels()) {
				if (!TimeFlowEntitySync.anyToldIn(other)) {
					untold = other;
				}
			}
			helper.assertTrue(untold != null, "Fixture: every level has an entity told a rate");
			helper.assertTrue(TimeFlowCatchUp.sendsPeriodicTime(catchingUp, untold),
					"A server catching up held the periodic time of a level where no entity is told a rate");
			helper.assertTrue(TimeFlowCatchUp.sendsPeriodicTime(catchingUp, "another", false),
					"A server catching up held the periodic time of a level told no rate");
			helper.assertTrue(!TimeFlowCatchUp.sendsPeriodicTime(catchingUp, level),
					"A server catching up sent the periodic time of a level with a told entity, which sets its clients' step index back");
			helper.assertTrue(!catchingUp.begin(130L * TICK + 2L * MS, 130L * TICK, TICK)
					&& catchingUp.takeHeldTimes().equals(List.of(level.dimension())),
					"Not just the periodic time held back was sent when the server was on time again");
		}
		finally {
			TimeFlowFields.remove(level.getServer(), field);
			entities.forEach(Entity::discard);
		}
		helper.succeed();
	}
}
