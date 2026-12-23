package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import rotp.core.api.time.TimeFlowFields;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The slanted way a soul ascends (SoulAscensionMotion), in a world: up and forward, the way its body faced as it died,
 * steeper over a low wall, along a high one, straight up in a closed room or under a low ceiling; chosen once by the
 * blocks round the place of death; as fast as 1.16's whatever its life; the same place on the
 * server and on a client, one that begins to track the soul late too; kept in the soul's tag. High over the test
 * structures, where nothing else stands.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulMotionGameTests {
	private static final String BATCH = "soul_motion";
	// a short life, the design's, and the longest (Resolve 5 in hardcore)
	private static final int[] LIVES = {60, 200, 450};
	private static final int LATE = 20;
	private static final int PLACE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private SoulMotionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulAscendsTheWayItsBodyFaced(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 60, 1));
		for (int eighth = 0; eighth < 8; eighth++) {
			float body = 45.0F * eighth;
			Cow dead = cow(helper, ground, body);
			// its head turned aside and its look down: the body gives the way
			dead.setYRot(body + 40.0F);
			dead.setYHeadRot(body + 40.0F);
			dead.setXRot(50.0F);
			SoulEntity soul = new SoulEntity(helper.getLevel(), dead, 200);
			way(faults, "of a body facing " + body, soul, body, 1.0F);
			Vec3 forward = SoulAscensionMotion.heading(body);
			for (int age : new int[] {60, 120, 200}) {
				Vec3 gone = SoulAscensionMotion.offset(age, 200, soul.getAscendYaw(), soul.getSlant());
				double ahead = gone.dot(forward);
				double aside = gone.subtract(forward.scale(ahead)).horizontalDistance();
				if (ahead < 1.0D || aside > 1.0E-6D || gone.y < 0.03D * age) {
					faults.add("the soul of a body facing " + body + " is " + ahead + " ahead of it, " + aside
							+ " aside and " + gone.y + " up at tick " + age + "; up and straight ahead");
				}
			}
			SoulEntity seen = tracked(helper, soul);
			if (Math.abs(Mth.wrapDegrees(seen.getBodyYaw(1.0F) - body)) > 1.0E-3F) {
				faults.add("the soul of a body facing " + body + " faces " + seen.getBodyYaw(1.0F)
						+ "; as the body did");
			}
		}
		helper.assertTrue(faults.isEmpty(), "A soul's way: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulKeepsOffAWallBeforeItsBody(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 60, 1));
		try (Blocked blocks = new Blocked(helper.getLevel(), ground)) {
			// it died looking south, straight at a cliff two blocks off
			blocks.fill(-11, 0, 2, 11, 15, 11);
			SoulEntity cliff = soul(helper, ground, 0.0F);
			way(faults, "with a cliff before it", cliff, 90.0F, 1.0F);
			free(helper, faults, "with a cliff before it", cliff);
			// the way is chosen once: the cliff gone, it still ascends along it
			blocks.close();
			way(faults, "once the cliff is gone", cliff, 90.0F, 1.0F);
			// a corner: the cliff goes round to its right
			blocks.fill(-11, 0, 2, 11, 15, 11);
			blocks.fill(-11, 0, -11, -2, 15, 11);
			SoulEntity corner = soul(helper, ground, 0.0F);
			way(faults, "in a corner of cliffs", corner, -90.0F, 1.0F);
			free(helper, faults, "in a corner of cliffs", corner);
			blocks.close();
			// walls it can pass over: one of three blocks as it goes, one of four steeper; five lead it along
			double[][] walls = {{3.0D, 0.0D, 1.0D}, {4.0D, 0.0D, 0.6D}, {5.0D, 90.0D, 1.0D}};
			for (double[] wall : walls) {
				blocks.fill(-11, 0, 2, 11, (int) wall[0] - 1, 2);
				SoulEntity over = soul(helper, ground, 0.0F);
				String where = "with a wall of " + (int) wall[0] + " before it";
				way(faults, where, over, (float) wall[1], (float) wall[2]);
				free(helper, faults, where, over);
				double crown = SoulAscensionMotion.crownHeight(SoulAscensionMotion.Obstacles.in(helper.getLevel()),
						over.getAnchor(), over.getAscendYaw(), over.getSlant(), over.getSpan());
				if (crown != 10.5D) {
					faults.add(where + " its clouds hang " + crown + " up; at the open sky's 10.5");
				}
				blocks.close();
			}
			// a room of 5 by 5 by 7 in the rock: high enough to slant, but closed on every side
			blocks.fill(-11, 0, -11, 11, 15, 11);
			blocks.clear(-2, 0, -2, 2, 6, 2);
			SoulEntity room = soul(helper, ground, 0.0F);
			way(faults, "in a closed room", room, 0.0F, 0.0F);
			double crown = SoulAscensionMotion.crownHeight(SoulAscensionMotion.Obstacles.in(helper.getLevel()),
					room.getAnchor(), room.getAscendYaw(), room.getSlant(), room.getSpan());
			if (Math.abs(crown - 6.65D) > 1.0E-9D) {
				faults.add("in a closed room 7 high the clouds hang " + crown + " up; just under its ceiling, at 6.65");
			}
		}
		helper.assertTrue(faults.isEmpty(), "A soul's way: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulUnderACeilingAscendsStraighter(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 60, 1));
		// how high a roof over the body and its way, how long the soul lives: the slant, how high the clouds, their
		// form; under a low ceiling straight up, whatever the life; a roof that leaves the soul of 200 ticks all its
		// slant leaves the longest life's, which goes higher, less
		double[][] roofs = {{3.0D, 60, 0.0D, 2.65D}, {3.0D, 200, 0.0D, 2.65D}, {3.0D, 450, 0.0D, 2.65D},
				{8.0D, 200, 3.0D / 6.5D, 7.4D}, {12.0D, 450, 7.0D / 16.5D, 11.4D}};
		for (double[] roof : roofs) {
			try (Blocked blocks = new Blocked(level, ground)) {
				int up = (int) roof[0];
				int life = (int) roof[1];
				blocks.fill(-6, up, -6, 6, up, 6);
				SoulEntity soul = soul(helper, ground, 0.0F, life);
				double crown = SoulAscensionMotion.crownHeight(SoulAscensionMotion.Obstacles.in(level), soul.getAnchor(),
						soul.getAscendYaw(), soul.getSlant(), soul.getSpan());
				Mode mode = SoulAscensionMotion.mode(soul.getSlant());
				Vec3 end = SoulAscensionMotion.offset(life, life, soul.getAscendYaw(), soul.getSlant());
				double away = Math.min(0.032D * life, 9.0D) * roof[2];
				if (Math.abs(soul.getSlant() - roof[2]) > 1.0E-6D || Math.abs(crown - roof[3]) > 1.0E-9D
						|| mode != (up < 5 ? Mode.LOW_CEILING : Mode.UNDER_CEILING)
						|| Math.abs(end.horizontalDistance() - away) > 1.0E-6D
						|| Math.abs(end.y - 0.04D * life) > 1.0E-9D) {
					faults.add("under a roof " + up + " up a soul of " + life + " ticks slants by " + soul.getSlant()
							+ " to " + end + ", its clouds " + crown + " up, " + mode + "; expected a slant of "
							+ roof[2] + ", clouds at " + roof[3]);
				}
			}
		}
		helper.assertTrue(faults.isEmpty(), "A soul under a ceiling: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 480, batch = BATCH)
	public static void soulIsAtOnePlaceOnBothSides(GameTestHelper helper) {
		// a soul of each life: one client tracks it from its start, one from its 20th tick, after the body was pushed
		// aside and turned
		ServerLevel level = helper.getLevel();
		int count = LIVES.length;
		Cow[] origins = new Cow[count];
		SoulEntity[] souls = new SoulEntity[count];
		Vec3[] died = new Vec3[count];
		SoulEntity[] early = new SoulEntity[count];
		SoulEntity[] late = new SoulEntity[count];
		List<Map<Integer, Vec3>> paths = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			origins[i] = cow(helper, helper.absolutePos(new BlockPos(1 + 4 * i, 60, 1)), 30.0F);
			helper.assertTrue(level.addFreshEntity(origins[i]), "Fixture: could not add the cow");
			origins[i].setHealth(0.0F);
			souls[i] = new SoulEntity(level, origins[i], LIVES[i]);
			died[i] = origins[i].position();
			helper.assertTrue(level.addFreshEntity(souls[i]), "Fixture: could not add the soul");
			early[i] = tracked(helper, souls[i]);
			paths.add(new HashMap<>(Map.of(0, souls[i].position())));
		}
		List<String> faults = new ArrayList<>();
		helper.onEachTick(() -> {
			for (int i = 0; i < count; i++) {
				SoulEntity soul = souls[i];
				if (soul.isRemoved()) {
					continue;
				}
				String life = "a soul of " + LIVES[i] + " ticks";
				paths.get(i).put(soul.tickCount, soul.position());
				if (soul.tickCount == 10) {
					origins[i].moveTo(died[i].x + 3.0D, died[i].y - 1.0D, died[i].z + 2.0D, 160.0F, 0.0F);
				}
				if (soul.tickCount == LATE) {
					late[i] = tracked(helper, soul);
					if (late[i].position().distanceTo(soul.position()) > 0.001D || late[i].xo != late[i].getX()) {
						faults.add("a client that begins to track " + life + " at " + soul.position() + " puts it at "
								+ late[i].position() + ", coming from x " + late[i].xo);
					}
				}
				compare(faults, life + " from its start", soul, early[i], soul.tickCount);
				if (late[i] != null) {
					compare(faults, life + " from its 20th tick", soul, late[i], soul.tickCount - LATE);
				}
			}
		});
		helper.runAfterDelay(LIVES[count - 1] + 10, () -> {
			try {
				for (int i = 0; i < count; i++) {
					int life = LIVES[i];
					Map<Integer, Vec3> path = paths.get(i);
					helper.assertTrue(path.size() == life + 1 && path.containsKey(life) && late[i] != null,
							"Fixture: the soul of " + life + " ticks was seen at " + path.size() + " ticks");
					SoulEntity soul = souls[i];
					if (!soul.getAnchor().equals(died[i]) || !late[i].getAnchor().equals(died[i])
							|| late[i].getAscendYaw() != soul.getAscendYaw() || late[i].getSlant() != soul.getSlant()
							|| soul.getSlant() != 1.0F) {
						faults.add("a client that tracks a soul of " + life + " ticks late has it ascend from "
								+ late[i].getAnchor() + " toward " + late[i].getAscendYaw() + ", slanted by "
								+ late[i].getSlant() + "; it left its body at " + died[i] + " toward "
								+ soul.getAscendYaw() + ", slanted by " + soul.getSlant());
					}
					speeds(faults, life, path, paths.get(1), LIVES[1]);
				}
				// the server's own word on where the soul is comes late: a client does not leap there
				Vec3 at = late[0].position();
				late[0].setYRot(-10.0F);
				late[0].setXRot(0.0F);
				late[0].lerpTo(at.x + 1.0D, at.y - 2.0D, at.z, 50.0F, 10.0F, 3);
				if (late[0].lerpTargetYRot() != 50.0F || late[0].lerpTargetXRot() != 10.0F) {
					faults.add("a client's soul turns to " + late[0].lerpTargetYRot() + "/" + late[0].lerpTargetXRot()
							+ "; the server's look is 50/10");
				}
				// the look comes every ten ticks: the head turns evenly meanwhile
				for (int tick = 1; tick <= 11; tick++) {
					late[0].turnLook();
					float share = Math.min(tick, 10) / 10.0F;
					if (Math.abs(late[0].getYRot() - (-10.0F + 60.0F * share)) > 0.01F
							|| Math.abs(late[0].getXRot() - 10.0F * share) > 0.01F) {
						faults.add(tick + " ticks after the server's look a client's soul looks " + late[0].getYRot() + "/"
								+ late[0].getXRot());
					}
				}
				if (!late[0].position().equals(at)) {
					faults.add("a position from the server has a client's soul leap from " + at + " to "
							+ late[0].position());
				}
				helper.assertTrue(faults.isEmpty(), "A soul on the server and on its clients: " + faults);
			}
			finally {
				for (int i = 0; i < count; i++) {
					souls[i].discard();
					origins[i].discard();
				}
			}
			helper.succeed();
		});
	}

	// 1.16's soul rose 0.04 blocks a tick whatever its life: as far up in all, as fast a fifth, two, three and four
	// fifths into its life as the soul of 200 ticks; sideways never faster than 0.055 a tick
	private static void speeds(List<String> faults, int life, Map<Integer, Vec3> path, Map<Integer, Vec3> design,
			int designLife) {
		double rise = path.get(life).y - path.get(0).y;
		if (Math.abs(rise - 0.04D * life) > 1.0E-6D) {
			faults.add("a soul of " + life + " ticks rises " + rise + "; 0.04 a tick, " + 0.04D * life);
		}
		for (int fifth = 1; fifth < 5; fifth++) {
			int tick = life * fifth / 5;
			int designTick = designLife * fifth / 5;
			double step = path.get(tick + 1).y - path.get(tick).y;
			double designStep = design.get(designTick + 1).y - design.get(designTick).y;
			if (Math.abs(step - designStep) > 0.001D) {
				faults.add("a soul of " + life + " ticks rises " + step + " in its tick " + tick + ", the soul of "
						+ designLife + " ticks " + designStep + " as far into its life");
			}
		}
		for (int tick = 0; tick < life; tick++) {
			double sideways = path.get(tick + 1).subtract(path.get(tick)).horizontalDistance();
			if (sideways > 0.055D) {
				faults.add("a soul of " + life + " ticks moves " + sideways + " sideways in its tick " + tick);
				break;
			}
		}
	}

	private static void compare(List<String> faults, String since, SoulEntity server, SoulEntity client, int ticks) {
		while (client.tickCount < ticks) {
			clientTick(client);
		}
		Vec3 there = client.position();
		if (there.distanceTo(server.position()) > 0.001D && faults.size() < 6) {
			faults.add("at tick " + server.tickCount + " a client that tracks it " + since + " has the soul at " + there
					+ ", the server at " + server.position());
		}
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH)
	public static void clientsSoulKeepsUpInAChangingTimeField(GameTestHelper helper) {
		// a field speeds the soul's ticks up fourfold, then twofold, then is gone; a client hears of each change two
		// ticks late, and of the soul's place and look every ten ticks
		ServerLevel level = helper.getLevel();
		Cow origin = cow(helper, helper.absolutePos(new BlockPos(1, 60, 1)), 0.0F);
		helper.assertTrue(level.addFreshEntity(origin), "Fixture: could not add the cow");
		origin.setHealth(0.0F);
		SoulEntity soul = new SoulEntity(level, origin, 200);
		soul.setYRot(50.0F);
		helper.assertTrue(level.addFreshEntity(soul), "Fixture: could not add the soul");
		SoulEntity seen = tracked(helper, soul);
		seen.setYRot(0.0F);
		UUID field = TimeFlowFields.add(level.getServer(), quick(soul, 4.0F));
		List<String> faults = new ArrayList<>();
		List<Float> told = new ArrayList<>(List.of(1.0F, 1.0F));
		helper.onEachTick(() -> {
			if (soul.isRemoved()) {
				return;
			}
			int tick = told.size() - 2;
			float rate = TimeFlowEntitySync.toldRate(soul);
			told.add(Float.isNaN(rate) ? 1.0F : rate);
			double height = seen.getY();
			int steps = TimeFlowEntitySync.tickedInFullByClients(seen)
					? TimeFlowEntityClock.stepsAt(level.getGameTime(), told.get(tick)) : 1;
			for (int step = 0; step < steps; step++) {
				clientTick(seen);
			}
			if (seen.getY() < height || seen.position().distanceTo(soul.position()) > 0.9D) {
				faults.add("in tick " + tick + " the client has the soul at " + seen.position() + ", " + height
						+ " high the tick before; the server at " + soul.position());
			}
			if (tick % 10 == 9) {
				seen.lerpTo(soul.getX(), soul.getY(), soul.getZ(), soul.getYRot(), soul.getXRot(), 3);
			}
			if (tick == 20) {
				TimeFlowFields.update(level.getServer(), field, quick(soul, 2.0F));
			}
			else if (tick == 40) {
				TimeFlowFields.remove(level.getServer(), field);
			}
		});
		helper.runAfterDelay(150, () -> {
			try {
				int ticks = told.size() - 2;
				if (!soul.isRemoved() || ticks < 105 || ticks > 130 || seen.lifeSpanLeft(true) > 3) {
					faults.add("the server's soul ended after " + ticks + " ticks (removed: " + soul.isRemoved()
							+ "), the client's had " + seen.lifeSpanLeft(true) + " left; after about 120, none");
				}
				if (Math.abs(seen.getYRot() - 50.0F) > 0.01F) {
					faults.add("the client's soul looks toward " + seen.getYRot() + "; the server's look is 50");
				}
				helper.assertTrue(faults.isEmpty(), "A soul in a changing time field, " + faults.size() + " faults: "
						+ faults.stream().limit(4).toList());
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
				soul.discard();
				origin.discard();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
	public static void mobInAQuickTimeFieldKeepsBodyAndSoul(GameTestHelper helper) {
		// the body takes four ticks between two turns of its soul, and is taken away 20 after its death
		ServerLevel level = helper.getLevel();
		Cow body = cow(helper, helper.absolutePos(new BlockPos(1, 60, 1)), 0.0F);
		// a young one leaves nothing behind
		body.setBaby(true);
		helper.assertTrue(level.addFreshEntity(body), "Fixture: could not add the cow");
		StandPower power = PowerClass.STAND.attachGet(body);
		power.setStand(ModStands.STAR_PLATINUM.get());
		power.setResolveLevel(1);
		UUID field = TimeFlowFields.add(level.getServer(), new TimeFlowFields.Field(
				JojoMod.resLoc("gametest_soul_motion"), TimeFlowFields.Scope.dimension(level.dimension()), 4.0F,
				entity -> entity == body || entity instanceof SoulEntity soul && soul.getOriginEntity() == body));
		body.hurt(level.damageSources().generic(), 100.0F);
		List<SoulEntity> souls = level.getEntitiesOfClass(SoulEntity.class, body.getBoundingBox().inflate(4.0D),
				soul -> soul.getOriginEntity() == body);
		helper.runAfterDelay(30, () -> {
			try {
				helper.assertTrue(body.isDeadOrDying() && souls.size() == 1,
						"Fixture: " + souls.size() + " souls rose from the cow, dead: " + body.isDeadOrDying());
				SoulEntity soul = souls.getFirst();
				Vec3 end = soul.getAnchor().add(SoulAscensionMotion.offset(soul.getInitialLifeSpan(),
						soul.getInitialLifeSpan(), soul.getAscendYaw(), soul.getSlant()));
				helper.assertTrue(soul.isRemoved() && soul.position().distanceTo(end) < 1.0E-6D,
						"In a fourfold time field the soul of a mob came to " + soul.position() + " in "
								+ soul.tickCount + " of its " + soul.getInitialLifeSpan() + " ticks (removed: "
								+ soul.isRemoved() + "); its path ends at " + end);
				helper.assertTrue(body.tickCount > 50, "Fixture: the body took " + body.tickCount
						+ " ticks beside its soul's " + soul.tickCount + "; no fourfold field held it");
				helper.assertTrue(body.isRemoved(), "The body still lies there after its soul's ascension");
			}
			finally {
				TimeFlowFields.remove(level.getServer(), field);
				souls.forEach(SoulEntity::discard);
				body.discard();
				// the Stand's disc, by the settings
				level.getEntitiesOfClass(ItemEntity.class, body.getBoundingBox().inflate(2.0D).expandTowards(0.0D,
						-64.0D, 0.0D)).forEach(ItemEntity::discard);
			}
			helper.succeed();
		});
	}

	private static TimeFlowFields.Field quick(SoulEntity soul, float rate) {
		return new TimeFlowFields.Field(JojoMod.resLoc("gametest_soul_motion"),
				TimeFlowFields.Scope.dimension(soul.level().dimension()), rate, entity -> entity == soul);
	}

	// a client's tick of an entity: the level counts its age, then ticks it
	private static void clientTick(SoulEntity soul) {
		soul.tickCount++;
		soul.tickAs(true);
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulsWayIsKeptInItsTag(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 60, 1));
		try (Blocked blocks = new Blocked(level, ground)) {
			// a roof, so that the slant is neither all nor nothing
			blocks.fill(-6, 8, -6, 6, 8, 6);
			SoulEntity soul = soul(helper, ground, 40.0F);
			CompoundTag tag = soul.saveWithoutId(new CompoundTag());
			// as if saved 70 ticks into its life
			tag.putInt("LifeSpan", 130);
			SoulEntity loaded = new SoulEntity(ModEntityTypes.SOUL.get(), level);
			loaded.load(tag);
			Vec3 place = soul.getAnchor().add(SoulAscensionMotion.offset(70.0D, 200, soul.getAscendYaw(), soul.getSlant()));
			if (!loaded.getAnchor().equals(soul.getAnchor()) || loaded.getAscendYaw() != soul.getAscendYaw()
					|| loaded.getSlant() != soul.getSlant() || !(soul.getSlant() > 0.0F && soul.getSlant() < 1.0F)
					|| loaded.pathPosition(false).distanceTo(place) > 1.0E-9D) {
				faults.add("a soul loaded again ascends from " + loaded.getAnchor() + " toward " + loaded.getAscendYaw()
						+ ", slanted by " + loaded.getSlant() + ", now at " + loaded.pathPosition(false) + "; saved: "
						+ soul.getAnchor() + ", " + soul.getAscendYaw() + ", " + soul.getSlant() + ", " + place);
			}
			// one saved before souls slanted goes on straight up from where it is
			for (String key : new String[] {"AnchorX", "AnchorY", "AnchorZ", "AscendYaw", "Slant"}) {
				tag.remove(key);
			}
			SoulEntity old = new SoulEntity(ModEntityTypes.SOUL.get(), level);
			old.load(tag);
			Vec3 now = old.pathPosition(false);
			old.tickCount = 20;
			Vec3 later = old.pathPosition(true).subtract(now);
			if (now.distanceTo(soul.position()) > 1.0E-9D || later.horizontalDistance() > 1.0E-9D || later.y < 0.5D) {
				faults.add("a soul saved without a way goes on from " + now + ", in 20 ticks by " + later
						+ "; straight up from where it was, " + soul.position());
			}
		}
		helper.assertTrue(faults.isEmpty(), "A soul's way in its tag: " + faults);
		helper.succeed();
	}

	// no part of its way leads the soul's middle into a wall
	private static void free(GameTestHelper helper, List<String> faults, String where, SoulEntity soul) {
		for (int age = 0; age <= soul.getInitialLifeSpan(); age++) {
			Vec3 middle = soul.getAnchor().add(0.0D, 0.9D, 0.0D).add(SoulAscensionMotion.offset(age,
					soul.getInitialLifeSpan(), soul.getAscendYaw(), soul.getSlant()));
			if (!helper.getLevel().getBlockState(BlockPos.containing(middle)).isAir()) {
				faults.add(where + " the soul is in the wall at tick " + age + ", "
						+ middle.subtract(soul.getAnchor()));
				return;
			}
		}
	}

	private static void way(List<String> faults, String where, SoulEntity soul, float yaw, float slant) {
		if (SoulAscensionMotion.heading(soul.getAscendYaw()).distanceTo(SoulAscensionMotion.heading(yaw)) > 1.0E-6D
				|| soul.getSlant() != slant) {
			faults.add(where + " it ascends toward " + soul.getAscendYaw() + ", slanted by " + soul.getSlant() + "; expected "
					+ yaw + " and " + slant);
		}
	}

	private static Cow cow(GameTestHelper helper, BlockPos ground, float yaw) {
		Cow origin = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(origin != null, "Fixture: could not create the cow");
		origin.setNoAi(true);
		origin.setNoGravity(true);
		Vec3 pos = Vec3.atBottomCenterOf(ground);
		origin.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
		origin.setYBodyRot(yaw);
		return origin;
	}

	private static SoulEntity soul(GameTestHelper helper, BlockPos ground, float yaw) {
		return soul(helper, ground, yaw, 200);
	}

	private static SoulEntity soul(GameTestHelper helper, BlockPos ground, float yaw, int life) {
		return new SoulEntity(helper.getLevel(), cow(helper, ground, yaw), life);
	}

	// what a client makes of a soul it begins to track
	private static SoulEntity tracked(GameTestHelper helper, SoulEntity soul) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			soul.writeSpawnData(buf);
			SoulEntity seen = new SoulEntity(ModEntityTypes.SOUL.get(), helper.getLevel());
			seen.readSpawnData(buf);
			return seen;
		}
		finally {
			buf.release();
		}
	}

	/** Stone put into the air round a place within one tick, and what was there put back. */
	private static final class Blocked implements AutoCloseable {
		private final ServerLevel level;
		private final BlockPos middle;
		private final Map<BlockPos, BlockState> before = new HashMap<>();

		Blocked(ServerLevel level, BlockPos middle) {
			this.level = level;
			this.middle = middle;
		}

		void fill(int x0, int y0, int z0, int x1, int y1, int z1) {
			set(x0, y0, z0, x1, y1, z1, Blocks.STONE.defaultBlockState());
		}

		void clear(int x0, int y0, int z0, int x1, int y1, int z1) {
			set(x0, y0, z0, x1, y1, z1, Blocks.AIR.defaultBlockState());
		}

		private void set(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(x0, y0, z0), middle.offset(x1, y1, z1))) {
				BlockPos at = pos.immutable();
				before.putIfAbsent(at, level.getBlockState(at));
				level.setBlock(at, state, PLACE);
			}
		}

		@Override
		public void close() {
			before.forEach((pos, state) -> level.setBlock(pos, state, PLACE));
			before.clear();
		}
	}
}
