package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulEntity;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The slanted way a soul ascends (SoulAscensionMotion), in a world: chosen once by the blocks round the place of death,
 * straight up in a closed room or under a low ceiling; the same place on the server and on a client, one that begins to
 * track the soul late too; kept in the soul's tag. High over the test structures, where nothing else stands.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulMotionGameTests {
	private static final String BATCH = "soul_motion";
	private static final int LIFE = 60;
	private static final int PLACE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private SoulMotionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulAscendsBehindItsBodyOrTheMostOpenWay(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 60, 1));
		try (Blocked blocks = new Blocked(helper.getLevel(), ground)) {
			// it died looking south: behind it is north
			way(faults, "in an open field", soul(helper, ground, 0.0F), 180.0F, 1.0F);
			way(faults, "in an open field, turned", soul(helper, ground, 75.0F), -105.0F, 1.0F);
			// a cliff two blocks behind the body
			blocks.fill(-11, 0, -11, 11, 15, -2);
			SoulEntity cliff = soul(helper, ground, 0.0F);
			way(faults, "with a cliff behind it", cliff, -90.0F, 1.0F);
			// the way is chosen once: the cliff gone, it still ascends to the side
			blocks.close();
			way(faults, "once the cliff is gone", cliff, -90.0F, 1.0F);
			// a room of 5 by 5 by 7 in the rock: high enough to slant, but closed on every side
			blocks.fill(-11, 0, -11, 11, 15, 11);
			blocks.clear(-2, 0, -2, 2, 6, 2);
			SoulEntity room = soul(helper, ground, 0.0F);
			way(faults, "in a closed room", room, 180.0F, 0.0F);
			double crown = SoulAscensionMotion.crownHeight(SoulAscensionMotion.Obstacles.in(helper.getLevel()),
					room.getAnchor(), room.getAscendYaw(), room.getSlant());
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
		// how high a roof over the body and its way: the slant, how high the clouds, their form
		double[][] roofs = {{3.0D, 0.0D, 2.65D}, {8.0D, 3.0D / 6.5D, 7.4D}};
		for (double[] roof : roofs) {
			try (Blocked blocks = new Blocked(level, ground)) {
				int up = (int) roof[0];
				blocks.fill(-6, up, -6, 6, up, 6);
				SoulEntity soul = soul(helper, ground, 0.0F);
				double crown = SoulAscensionMotion.crownHeight(SoulAscensionMotion.Obstacles.in(level), soul.getAnchor(),
						soul.getAscendYaw(), soul.getSlant());
				Mode mode = SoulAscensionMotion.mode(soul.getSlant());
				Vec3 end = SoulAscensionMotion.offset(200.0D, 200, soul.getAscendYaw(), soul.getSlant());
				if (Math.abs(soul.getSlant() - roof[1]) > 1.0E-6D || Math.abs(crown - roof[2]) > 1.0E-9D
						|| mode != (up < 5 ? Mode.LOW_CEILING : Mode.UNDER_CEILING)
						|| Math.abs(end.horizontalDistance() - 6.4D * roof[1]) > 1.0E-6D || Math.abs(end.y - 8.0D) > 1.0E-9D) {
					faults.add("under a roof " + up + " up the soul slants by " + soul.getSlant() + " to " + end
							+ ", its clouds " + crown + " up, " + mode + "; expected a slant of " + roof[1] + ", clouds at "
							+ roof[2]);
				}
			}
		}
		helper.assertTrue(faults.isEmpty(), "A soul under a ceiling: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH)
	public static void soulIsAtOnePlaceOnBothSides(GameTestHelper helper) {
		// one client tracks the soul from its start, one from its 20th tick, after the body was pushed aside and turned
		ServerLevel level = helper.getLevel();
		Cow origin = cow(helper, helper.absolutePos(new BlockPos(1, 60, 1)), 30.0F);
		helper.assertTrue(level.addFreshEntity(origin), "Fixture: could not add the cow");
		origin.setHealth(0.0F);
		SoulEntity soul = new SoulEntity(level, origin, LIFE);
		Vec3 died = origin.position();
		helper.assertTrue(level.addFreshEntity(soul), "Fixture: could not add the soul");
		SoulEntity early = tracked(helper, soul);
		SoulEntity[] late = new SoulEntity[1];
		int[] seen = new int[2];
		List<String> faults = new ArrayList<>();
		helper.onEachTick(() -> {
			if (soul.isRemoved()) {
				return;
			}
			if (soul.tickCount == 10) {
				origin.moveTo(died.x + 3.0D, died.y - 1.0D, died.z + 2.0D, 160.0F, 0.0F);
			}
			if (soul.tickCount == 20) {
				late[0] = tracked(helper, soul);
				seen[1] = soul.tickCount;
				if (late[0].position().distanceTo(soul.position()) > 0.001D || late[0].xo != late[0].getX()) {
					faults.add("a client that begins to track the soul at " + soul.position() + " puts it at "
							+ late[0].position() + ", coming from x " + late[0].xo);
				}
			}
			compare(faults, "from the soul's start", soul, early, soul.tickCount);
			if (late[0] != null) {
				compare(faults, "from its 20th tick", soul, late[0], soul.tickCount - seen[1]);
			}
			seen[0]++;
		});
		helper.runAfterDelay(LIFE + 10, () -> {
			try {
				helper.assertTrue(seen[0] >= LIFE && late[0] != null, "Fixture: the soul was seen for " + seen[0] + " ticks");
				if (!soul.getAnchor().equals(died) || !late[0].getAnchor().equals(died)
						|| late[0].getAscendYaw() != soul.getAscendYaw() || late[0].getSlant() != soul.getSlant()
						|| soul.getSlant() != 1.0F) {
					faults.add("a client that tracks the soul late has it ascend from " + late[0].getAnchor() + " toward "
							+ late[0].getAscendYaw() + ", slanted by " + late[0].getSlant() + "; it left its body at " + died
							+ " toward " + soul.getAscendYaw() + ", slanted by " + soul.getSlant());
				}
				// the server's own word on where the soul is comes late: a client keeps to the path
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
					faults.add("a position from the server moves a client's soul from " + at + " to " + late[0].position()
							+ "; it takes the look alone");
				}
				helper.assertTrue(faults.isEmpty(), "A soul on the server and on its clients: " + faults);
			}
			finally {
				soul.discard();
				origin.discard();
			}
			helper.succeed();
		});
	}

	private static void compare(List<String> faults, String since, SoulEntity server, SoulEntity client, int ticks) {
		client.tickCount = ticks;
		Vec3 there = client.pathPosition(true);
		if (there.distanceTo(server.position()) > 0.001D && faults.size() < 6) {
			faults.add("at tick " + server.tickCount + " a client that tracks it " + since + " has the soul at " + there
					+ ", the server at " + server.position());
		}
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
		return origin;
	}

	private static SoulEntity soul(GameTestHelper helper, BlockPos ground, float yaw) {
		return new SoulEntity(helper.getLevel(), cow(helper, ground, yaw), 200);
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
