package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.subsystems.soul.SoulEntity;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A soul's way up. 1.16's soul rose straight up, 0.04 blocks a tick, 8 blocks over its 200 ticks. The owner decided on
 * 12-21 that it ascends as Bucciarati does in Vento Aureo: along a slanted path that leaves the body nearly straight
 * up, glides away the way the body faced (owner, 12-22) and comes to rest under the clouds; as fast as 1.16's, 0.04 up
 * a tick and 0.032
 * away (9 at most), so a soul of 50 ticks comes 2 blocks up and 1.6 away.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulRiseGameTests {
	private static final int WAIT = 40;
	private static final int LIFE = 50;
	// the soul's place every tenth of its life, blocks away from the body and up (the design's table for a life of 200
	// ticks, two decimals; a quarter of it over 50)
	private static final double[][] PATH = {{0.00D, 0.00D}, {0.11D, 0.64D}, {0.50D, 1.39D}, {1.20D, 2.21D},
			{2.13D, 3.09D}, {3.20D, 4.00D}, {4.27D, 4.91D}, {5.20D, 5.79D}, {5.90D, 6.61D}, {6.29D, 7.36D},
			{6.40D, 8.00D}};
	private static final double SCALE = LIFE / 200.0D;
	private static final double ROUNDED = 0.0051D * SCALE;
	private static final double AT_REST = 0.01D;

	private SoulRiseGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80, batch = "soul_rise")
	public static void soulAscendsAlongASlantedPath(GameTestHelper helper) {
		Cow origin = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(origin != null, "Fixture: could not create the cow");
		// high over the test structures, where every way is open; its body faces south
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 60, 1)));
		origin.setNoAi(true);
		origin.setNoGravity(true);
		origin.moveTo(pos.x, pos.y, pos.z, 0, 0);
		origin.setYBodyRot(0.0F);
		helper.assertTrue(helper.getLevel().addFreshEntity(origin), "Fixture: could not add the cow");
		// dying, so that its soul stays; the soul holds its death animation short of removal
		origin.setHealth(0.0F);
		SoulEntity soul = new SoulEntity(helper.getLevel(), origin, LIFE);
		helper.assertTrue(helper.getLevel().addFreshEntity(soul), "Fixture: could not add the soul");
		Map<Integer, Vec3> path = new TreeMap<>();
		path.put(0, soul.position());
		helper.onEachTick(() -> {
			if (!soul.isRemoved()) {
				path.put(soul.tickCount, soul.position());
			}
		});
		helper.runAfterDelay(LIFE + 10, () -> {
			try {
				helper.assertTrue(path.size() == LIFE + 1 && path.containsKey(LIFE),
						"Fixture: the soul's path was seen at the ticks " + path.keySet());
				List<String> faults = new ArrayList<>();
				for (int i = 0; i < PATH.length; i++) {
					Vec3 at = path.get(i * LIFE / (PATH.length - 1)).subtract(pos);
					if (Math.abs(at.z - PATH[i][0] * SCALE) > ROUNDED || Math.abs(at.y - PATH[i][1] * SCALE) > ROUNDED
							|| Math.abs(at.x) > 1.0E-6D) {
						faults.add(i + " tenths into its life it is at " + at + ", expected " + PATH[i][1] * SCALE
								+ " up and " + PATH[i][0] * SCALE + " south");
					}
				}
				double leaves = path.get(1).subtract(path.get(0)).horizontalDistance();
				double rests = path.get(LIFE).subtract(path.get(LIFE - 1)).horizontalDistance();
				if (leaves > AT_REST || rests > AT_REST) {
					faults.add("it moves sideways " + leaves + " blocks in its first tick and " + rests
							+ " in its last; it sets off and comes to rest without a jerk");
				}
				helper.assertTrue(faults.isEmpty(), "The soul does not ascend along the slanted path: " + faults);
			}
			finally {
				soul.discard();
				origin.discard();
			}
			helper.succeed();
		});
	}

	// 1.16 SoulEntity counted tickCount against lifeSpan on both sides: the soul fire of its last 3 seconds and the soul
	// bar of the player who watches it ran on the client too. The port counts lifeSpan down on the server only; a client
	// has the life the soul had when it began to track it and the ticks it has seen since.
	@GameTest(template = "empty", timeoutTicks = 100, batch = "soul_rise")
	public static void soulLifeSpanOnAClientCountsDownLikeTheServers(GameTestHelper helper) {
		Cow origin = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(origin != null, "Fixture: could not create the cow");
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		origin.setNoAi(true);
		origin.setNoGravity(true);
		origin.moveTo(pos.x, pos.y, pos.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(origin), "Fixture: could not add the cow");
		origin.setHealth(0.0F);
		SoulEntity soul = new SoulEntity(helper.getLevel(), origin, 200);
		helper.assertTrue(helper.getLevel().addFreshEntity(soul), "Fixture: could not add the soul");
		SoulEntity trackedFromTheStart = tracked(helper, soul);
		helper.runAfterDelay(WAIT + 5, () -> {
			try {
				helper.assertTrue(!soul.isRemoved() && soul.tickCount >= WAIT,
						"Fixture: the soul is gone or did not tick: removed=" + soul.isRemoved() + " ticks=" + soul.tickCount);
				int server = soul.lifeSpanLeft(false);
				helper.assertTrue(server < 200 - WAIT / 2, "Fixture: the server's life span did not count down: " + server);
				trackedFromTheStart.tickCount = soul.tickCount;
				helper.assertTrue(trackedFromTheStart.lifeSpanLeft(true) == server,
						"A client that saw the soul from its start has " + trackedFromTheStart.lifeSpanLeft(true) + " ticks of life"
								+ " left after " + soul.tickCount + " ticks; the server counts " + server);
				helper.assertTrue(trackedFromTheStart.getInitialLifeSpan() == 200,
						"A client that saw the soul from its start has an initial life of " + trackedFromTheStart.getInitialLifeSpan());

				// a client that begins to track the soul now has its remaining life for lifeSpan, the full life for the bar
				SoulEntity trackedLate = tracked(helper, soul);
				helper.assertTrue(trackedLate.getInitialLifeSpan() == 200 && trackedLate.lifeSpanLeft(true) == server,
						"A client that began to track the soul with " + server + " ticks of its 200 left has an initial life of "
								+ trackedLate.getInitialLifeSpan() + " and " + trackedLate.lifeSpanLeft(true) + " left");
				trackedLate.tickCount = 25;
				helper.assertTrue(trackedLate.lifeSpanLeft(true) == server - 25,
						"25 ticks later the late client has " + trackedLate.lifeSpanLeft(true) + " ticks of life left, expected "
								+ (server - 25));

				// the renderer's fade: the full alpha at the start, nothing when the life is spent, for the late client too
				trackedLate.tickCount = 0;
				float atStart = SoulEntity.fadeAlpha(trackedLate.lifeSpanLeft(true), trackedLate.getInitialLifeSpan());
				trackedLate.tickCount = server - 10;
				float nearEnd = SoulEntity.fadeAlpha(trackedLate.lifeSpanLeft(true), trackedLate.getInitialLifeSpan());
				trackedLate.tickCount = server;
				float atEnd = SoulEntity.fadeAlpha(trackedLate.lifeSpanLeft(true), trackedLate.getInitialLifeSpan());
				helper.assertTrue(atStart == 0.75F && Math.abs(nearEnd - 0.15F) < 1.0E-4F && atEnd == 0.0F,
						"The fade of a client that began to track the 200 tick soul with " + server + " ticks left: alpha " + atStart
								+ " at its first tick, " + nearEnd + " ten ticks before the end, " + atEnd + " at the end; expected"
								+ " 0.75, 0.15 and 0, so that it fades out and does not vanish at 0.75");
				helper.assertTrue(SoulEntity.fadeAlpha(200, 200) == 0.75F && SoulEntity.fadeAlpha(50, 200) == 0.75F
						&& Math.abs(SoulEntity.fadeAlpha(25, 200) - 0.375F) < 1.0E-4F && SoulEntity.fadeAlpha(0, 200) == 0.0F
						&& SoulEntity.fadeAlpha(10, 0) == 0.0F,
						"The fade alpha of 200 ticks left, 50, 25 and 0 of 200, and of a soul without an initial life: "
								+ SoulEntity.fadeAlpha(200, 200) + ", " + SoulEntity.fadeAlpha(50, 200) + ", " + SoulEntity.fadeAlpha(25, 200)
								+ ", " + SoulEntity.fadeAlpha(0, 200) + ", " + SoulEntity.fadeAlpha(10, 0)
								+ "; expected 0.75, 0.75, 0.375, 0 and 0");

				// the soul fire of the last 60 ticks
				trackedFromTheStart.tickCount = 139;
				boolean before = SoulEntity.isResolveUpPhase(trackedFromTheStart.lifeSpanLeft(true));
				trackedFromTheStart.tickCount = 140;
				boolean at = SoulEntity.isResolveUpPhase(trackedFromTheStart.lifeSpanLeft(true));
				trackedFromTheStart.tickCount = 199;
				boolean last = SoulEntity.isResolveUpPhase(trackedFromTheStart.lifeSpanLeft(true));
				trackedFromTheStart.tickCount = 200;
				boolean over = SoulEntity.isResolveUpPhase(trackedFromTheStart.lifeSpanLeft(true));
				helper.assertTrue(!before && at && last && !over,
						"The client's soul fire phase of a 200 tick soul: tick 139 " + before + ", 140 " + at + ", 199 " + last
								+ ", 200 " + over + "; expected false, true, true, false");
			}
			finally {
				soul.discard();
				origin.discard();
			}
			helper.succeed();
		});
	}

	// what a client reads from the spawn data of a soul
	private static SoulEntity tracked(GameTestHelper helper, SoulEntity soul) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		soul.writeSpawnData(buf);
		SoulEntity seen = new SoulEntity(ModEntityTypes.SOUL.get(), helper.getLevel());
		seen.readSpawnData(buf);
		return seen;
	}
}
