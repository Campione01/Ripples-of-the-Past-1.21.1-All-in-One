package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.soul.SoulAscensionQuery;
import rotp.core.api.soul.SoulAscensionSuppressionProviders;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.SoulSpawnPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Mode;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.soul.SoulParticleBudget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The golden ascension: an ordinary death of a Stand user still lets its soul rise, now in gold, while a death that takes
 * the soul (a damage type in #jojo_ripples:suppresses_soul_ascension, or a suppression provider's answer, as The World
 * Over Heaven gives for its kills) spawns no soul at all, and the client, which holds its death screen for the soul, hears
 * at once that none comes. The look's arithmetic (SoulAscensionLook) and the particle budget are common code and are read
 * here; the client draws from them.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulAscensionSuppressionGameTests {
	private static final String BATCH = "soul_suppression";
	private static final ResourceLocation TEST_PROVIDER = JojoMod.resLoc("gametest_soul_plunder");
	private static final Set<UUID> PLUNDERED = ConcurrentHashMap.newKeySet();
	private static final ResourceLocation TEST_VESSEL = JojoMod.resLoc("gametest_soul_vessel");
	private static final UUID VESSEL_KILLER = UUID.fromString("6f4e1c2a-9b3d-4e57-8a10-5c2d7e9f3b41");
	private static boolean providerRegistered;
	private static boolean vesselRegistered;

	private SoulAscensionSuppressionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void ordinaryDeathLetsAGoldenSoulRise(GameTestHelper helper) {
		Victim victim = new Victim(helper, new BlockPos(1, 2, 1));
		try {
			victim.dies(helper.getLevel().damageSources().generic());
			List<SoulEntity> souls = victim.souls();
			check(helper, souls.size() == 1, "An ordinary death of a Stand user spawned " + souls.size() + " souls, not one");
			check(helper, victim.player.failedSpawnPackets.isEmpty() && victim.power.willSoulSpawn(),
					"After an ordinary death the client heard " + victim.player.failedSpawnPackets
							+ " and the server's soul flag is " + victim.power.willSoulSpawn() + "; the soul comes");
			check(helper, SoulAscensionLook.SOUL_TINT == 0xFFE866,
					"The soul's tint is " + Integer.toHexString(SoulAscensionLook.SOUL_TINT) + ", not the warm gold ffe866");
			SoulEntity seen = tracked(helper, souls.get(0));
			check(helper, Math.abs(seen.getAnchorY() - victim.player.getY()) < 1.0E-6D,
					"A client has the golden ascension's ground at " + seen.getAnchorY() + ", the user died at "
							+ victim.player.getY());
		}
		finally {
			victim.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void deathByASoulTakingDamageTypeLeavesNoSoul(GameTestHelper helper) {
		Victim struck = new Victim(helper, new BlockPos(1, 2, 1));
		Victim linked = new Victim(helper, new BlockPos(3, 2, 3));
		try {
			ServerLevel level = helper.getLevel();
			check(helper, SoulAscensionSuppressionProviders.isSuppressingDamage(soulTaking(level))
					&& !SoulAscensionSuppressionProviders.isSuppressingDamage(level.damageSources().generic()),
					"Fixture: the suppression tag is not read from the damage");
			struck.dies(soulTaking(level));
			struck.expectNoSoul(helper, "a damage type in #jojo_ripples:suppresses_soul_ascension");
			// a Stand's health link passes the damage that took the Stand on to its user
			linked.dies(new StandLinkDamageSource(level, linked.player, soulTaking(level)));
			linked.expectNoSoul(helper, "such damage through the Stand's health link");
		}
		finally {
			struck.close();
			linked.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void providerThatTakesTheSoulLeavesNoSoul(GameTestHelper helper) {
		registerTestProvider();
		Victim plundered = new Victim(helper, new BlockPos(1, 2, 1));
		Victim other = new Victim(helper, new BlockPos(3, 2, 3));
		PLUNDERED.add(plundered.player.getUUID());
		try {
			DamageSource source = helper.getLevel().damageSources().generic();
			plundered.dies(source);
			plundered.expectNoSoul(helper, "a provider's suppression");
			other.dies(source);
			check(helper, other.souls().size() == 1 && other.player.failedSpawnPackets.isEmpty(),
					"The same death of a user the provider passes spawned " + other.souls().size()
							+ " souls and told the client " + other.player.failedSpawnPackets + "; its soul must rise");
		}
		finally {
			PLUNDERED.remove(plundered.player.getUUID());
			plundered.close();
			other.close();
		}
		helper.succeed();
	}

	// a soul a sinner vessel harvests (TWOH's diary, Way to Heaven's bone, any add-on's) is taken: no soul ascends;
	// asking which vessel would harvest credits none
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void sinnerVesselHarvestTakesTheSoul(GameTestHelper helper) {
		registerTestVessel();
		ServerLevel level = helper.getLevel();
		FakePlayer killer = FakePlayerFactory.get(level, new GameProfile(VESSEL_KILLER, "SoulVesselTest"));
		ItemStack vessel = new ItemStack(Items.BOOK);
		killer.getInventory().setItem(0, vessel);
		try {
			Pillager sinner = EntityType.PILLAGER.create(level);
			Zombie zombie = EntityType.ZOMBIE.create(level);
			helper.assertTrue(sinner != null && zombie != null, "Fixture: could not create the victims");
			DamageSource hit = killer.damageSources().playerAttack(killer);
			Optional<ResourceLocation> harvest = SinnerVessels.harvestingVessel(sinner, hit);
			check(helper, harvest.equals(Optional.of(TEST_VESSEL)) && SinnerSoulLedger.effective(vessel) == 0,
					"A pillager killed by the vessel's holder is harvested by " + harvest + ", and the vessel holds "
							+ SinnerSoulLedger.effective(vessel) + " souls; expected " + TEST_VESSEL + " and none yet");
			check(helper, takesSoul(sinner, hit),
					"The soul of a pillager the vessel harvests would still ascend");
			DamageSource zombieHit = zombie.damageSources().mobAttack(zombie);
			check(helper, SinnerVessels.harvestingVessel(zombie, hit).isEmpty()
					&& SinnerVessels.harvestingVessel(sinner, zombieHit).isEmpty()
					&& !takesSoul(zombie, hit) && !takesSoul(sinner, zombieHit),
					"A zombie's soul, or a pillager's killed by a zombie, would be harvested");
			SinnerSoulLedger.setKind(vessel, "robber", 12);
			check(helper, SinnerVessels.harvestingVessel(sinner, hit).isEmpty() && !takesSoul(sinner, hit),
					"A vessel with all its robbers would still harvest a pillager: "
							+ SinnerVessels.harvestingVessel(sinner, hit));
			ItemStack fresh = new ItemStack(Items.BOOK);
			check(helper, SinnerSoulLedger.credit(fresh, sinner) == SinnerSoulLedger.Result.CREDITED_KIND
					&& SinnerSoulLedger.effective(fresh) == 1, "A pillager's credit no longer gives one soul");
		}
		finally {
			killer.getInventory().clearContent();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void goldenAscensionFollowsItsTimeline(GameTestHelper helper) {
		// 0-16 the crown spreads, 16-40 the light pours, the last 60 the resolve-up, the last 25 it all withdraws
		check(helper, Math.abs(SoulAscensionLook.cloudScale(10.0F) - 0.71875F) < 1.0E-4F
				&& SoulAscensionLook.cloudScale(16.0F) == 1.0F && SoulAscensionLook.cloudFade(8.0F, 192.0F) == 0.5F,
				"Crown at tick 10: scale " + SoulAscensionLook.cloudScale(10.0F) + "; at 16: "
						+ SoulAscensionLook.cloudScale(16.0F) + "; opacity at 8: " + SoulAscensionLook.cloudFade(8.0F, 192.0F));
		// clouds form and dissolve in dithered steps, drawn opaque; the light at their opening opens and closes with them
		check(helper, SoulAscensionLook.cloudDissolve(1.0F) == 0 && SoulAscensionLook.cloudDissolve(0.6F) == 1
				&& SoulAscensionLook.cloudDissolve(0.3F) == 2 && SoulAscensionLook.cloudDissolve(0.1F) == -1
				&& SoulAscensionLook.sourceOpening(0.375F) == 0.5F && SoulAscensionLook.sourceOpening(1.0F) == 1.0F,
				"Cloud pixels left at opacity 1, 0.6, 0.3, 0.1: steps " + SoulAscensionLook.cloudDissolve(1.0F) + ", "
						+ SoulAscensionLook.cloudDissolve(0.6F) + ", " + SoulAscensionLook.cloudDissolve(0.3F) + ", "
						+ SoulAscensionLook.cloudDissolve(0.1F) + " (expected 0, 1, 2, gone); light source at opacity 0.375: "
						+ SoulAscensionLook.sourceOpening(0.375F));
		check(helper, SoulAscensionLook.beamReach(16.0F, 184.0F) == 0.0F
				&& Math.abs(SoulAscensionLook.beamReach(32.0F, 168.0F) - 2.0F / 3.0F) < 1.0E-4F
				&& SoulAscensionLook.beamReach(100.0F, 100.0F) == 1.0F
				&& Math.abs(SoulAscensionLook.beamReach(190.0F, 10.0F) - 0.4F) < 1.0E-4F
				&& SoulAscensionLook.beamReach(200.0F, 0.0F) == 0.0F && SoulAscensionLook.cloudFade(200.0F, 0.0F) == 0.0F,
				"Shaft reach at ticks 16, 32, 100, 190, 200 of 200: " + SoulAscensionLook.beamReach(16.0F, 184.0F) + ", "
						+ SoulAscensionLook.beamReach(32.0F, 168.0F) + ", " + SoulAscensionLook.beamReach(100.0F, 100.0F)
						+ ", " + SoulAscensionLook.beamReach(190.0F, 10.0F) + ", " + SoulAscensionLook.beamReach(200.0F, 0.0F));
		check(helper, SoulAscensionLook.isResolveUp(60.0F) && !SoulAscensionLook.isResolveUp(61.0F)
				&& !SoulAscensionLook.isResolveUp(0.0F)
				&& SoulAscensionLook.glowBreathTicks(false) == 40 && SoulAscensionLook.glowBreathTicks(true) == 16,
				"The soul's glow breathes every " + SoulAscensionLook.glowBreathTicks(false) + " ticks and "
						+ SoulAscensionLook.glowBreathTicks(true) + " in the resolve-up; expected 40 and 16");
		// the glow: a quiet breath of a few hundredths, fuller frames and a white-gold heart in the resolve-up
		check(helper, SoulAscensionLook.glowFrame(0.0F, false) == 0 && SoulAscensionLook.glowFrame(10.0F, false) == 1
				&& SoulAscensionLook.glowFrame(20.0F, false) == 2 && SoulAscensionLook.glowFrame(30.0F, false) == 1
				&& SoulAscensionLook.glowFrame(0.0F, true) == 2 && SoulAscensionLook.glowFrame(4.0F, true) == 3
				&& SoulAscensionLook.glowFrame(12.0F, true) == 2
				&& SoulAscensionLook.glowScale(0.0F, false) == 1.0F
				&& Math.abs(SoulAscensionLook.glowScale(20.0F, false) - 1.03F) < 1.0E-5F
				&& Math.abs(SoulAscensionLook.glowScale(8.0F, true) - 1.07F) < 1.0E-5F
				&& Math.abs(SoulAscensionLook.glowAlpha(0.75F, false) - 0.9F) < 1.0E-5F
				&& SoulAscensionLook.glowAlpha(0.75F, true) == 1.0F
				&& Math.abs(SoulAscensionLook.glowAlpha(0.375F, false) - 0.45F) < 1.0E-5F,
				"Glow frames at ticks 0, 10, 20, 30: " + SoulAscensionLook.glowFrame(0.0F, false) + ", "
						+ SoulAscensionLook.glowFrame(10.0F, false) + ", " + SoulAscensionLook.glowFrame(20.0F, false) + ", "
						+ SoulAscensionLook.glowFrame(30.0F, false) + ", in the resolve-up at 0, 4, 12: "
						+ SoulAscensionLook.glowFrame(0.0F, true) + ", " + SoulAscensionLook.glowFrame(4.0F, true) + ", "
						+ SoulAscensionLook.glowFrame(12.0F, true) + "; size at rest, mid breath, resolve-up mid breath "
						+ SoulAscensionLook.glowScale(0.0F, false) + ", " + SoulAscensionLook.glowScale(20.0F, false) + ", "
						+ SoulAscensionLook.glowScale(8.0F, true) + "; opacity " + SoulAscensionLook.glowAlpha(0.75F, false)
						+ ", " + SoulAscensionLook.glowAlpha(0.75F, true) + ", fading " + SoulAscensionLook.glowAlpha(0.375F, false)
						+ "; expected 0 1 2 1, 2 3 2, 1.0 1.03 1.07, 0.9 1.0 0.45");
		// the light source changes frames slowly; in the resolve-up it keeps to its fullest
		check(helper, SoulAscensionLook.sourceFrame(0.0F, false) == 0 && SoulAscensionLook.sourceFrame(10.0F, false) == 1
				&& SoulAscensionLook.sourceFrame(25.0F, false) == 0 && SoulAscensionLook.sourceFrame(39.0F, false) == 3
				&& SoulAscensionLook.sourceFrame(40.0F, false) == 0
				&& SoulAscensionLook.sourceFrame(160.0F, true) == 1 && SoulAscensionLook.sourceFrame(170.0F, true) == 2
				&& SoulAscensionLook.sourceFrame(185.0F, true) == 2 && SoulAscensionLook.sourceFrame(199.0F, true) == 1,
				"Light source frames at ticks 0, 10, 25, 39, 40: " + SoulAscensionLook.sourceFrame(0.0F, false) + ", "
						+ SoulAscensionLook.sourceFrame(10.0F, false) + ", " + SoulAscensionLook.sourceFrame(25.0F, false) + ", "
						+ SoulAscensionLook.sourceFrame(39.0F, false) + ", " + SoulAscensionLook.sourceFrame(40.0F, false)
						+ "; in the resolve-up at 160, 170, 185, 199: " + SoulAscensionLook.sourceFrame(160.0F, true) + ", "
						+ SoulAscensionLook.sourceFrame(170.0F, true) + ", " + SoulAscensionLook.sourceFrame(185.0F, true) + ", "
						+ SoulAscensionLook.sourceFrame(199.0F, true) + "; expected 0 1 0 3 0 and 1 2 2 1");

		Site day = SoulAscensionLook.site(Double.POSITIVE_INFINITY, 200, false, 1.0F);
		Site night = SoulAscensionLook.site(Double.POSITIVE_INFINITY, 200, false, 0.0F);
		Site end = SoulAscensionLook.site(Double.POSITIVE_INFINITY, 200, true, 1.0F);
		Site low = SoulAscensionLook.site(3.0D, 200, false, 1.0F);
		check(helper, SoulAscensionLook.beamAlpha(day, false, false) == 0.24F
				&& Math.abs(SoulAscensionLook.beamAlpha(day, false, true) - 0.30F) < 1.0E-5F
				&& SoulAscensionLook.beamAlpha(day, true, true) == 0.10F
				&& SoulAscensionLook.beamAlpha(low, false, true) == 0.20F
				&& Math.abs(SoulAscensionLook.beamAlpha(night, false, true) - 0.255F) < 1.0E-5F,
				"Shaft opacity by day " + SoulAscensionLook.beamAlpha(day, false, false) + ", in the resolve-up "
						+ SoulAscensionLook.beamAlpha(day, false, true) + ", from the soul itself "
						+ SoulAscensionLook.beamAlpha(day, true, true) + ", under a low ceiling "
						+ SoulAscensionLook.beamAlpha(low, false, true) + ", at night " + SoulAscensionLook.beamAlpha(night, false, true)
						+ "; expected 0.24, 0.30 (never over 0.30), 0.10, 0.20 and 0.255");
		// one shaft from the light, two more leaning out only near, none of those under a low ceiling
		int leaningNear = SoulAscensionLook.obliqueShafts(Lod.NEAR, false);
		int leaningMid = SoulAscensionLook.obliqueShafts(Lod.MID, false);
		int leaningFar = SoulAscensionLook.obliqueShafts(Lod.FAR, false);
		int leaningLow = SoulAscensionLook.obliqueShafts(Lod.NEAR, true);
		check(helper, leaningNear == 2 && leaningMid == 0 && leaningFar == 0 && leaningLow == 0,
				"Leaning shafts near, at middle distance, far, near under a low ceiling: " + leaningNear + ", " + leaningMid
						+ ", " + leaningFar + ", " + leaningLow + "; expected 2, 0, 0, 0");
		// the crown in layers of clouds, fullest at its heart over the light; fewer layers farther away
		String layers = "";
		for (Lod lod : Lod.values()) {
			layers += SoulAscensionLook.outerClouds(lod, false) + " " + SoulAscensionLook.innerClouds(lod, false) + " "
					+ SoulAscensionLook.topClouds(lod, false) + ", ";
		}
		layers += SoulAscensionLook.outerClouds(Lod.NEAR, true) + " " + SoulAscensionLook.innerClouds(Lod.NEAR, true) + " "
				+ SoulAscensionLook.topClouds(Lod.NEAR, true);
		check(helper, layers.equals("6 3 3, 5 2 2, 4 0 1, 5 0 0"),
				"Clouds in the outer ring, the inner ring and over the light near, at middle distance, far, near under a"
						+ " low ceiling: " + layers + "; expected 6 3 3, 5 2 2, 4 0 1, 5 0 0");
		check(helper, day.skyFactor() == 1.0F && night.skyFactor() == 0.85F && end.skyFactor() == 0.85F,
				"Sky factor by day, at night, in a dimension without daylight: " + day.skyFactor() + ", "
						+ night.skyFactor() + ", " + end.skyFactor());
		check(helper, Math.abs(SoulAscensionLook.cloudHeight(200) - 10.5D) < 1.0E-9D
				&& Math.abs(SoulAscensionLook.cloudHeight(300) - 14.5D) < 1.0E-9D,
				"Crown height of a 200 and a 300 tick soul: " + SoulAscensionLook.cloudHeight(200) + ", "
						+ SoulAscensionLook.cloudHeight(300) + "; expected 10.5 and 2.5 over the last rise, 14.5");

		int near = 0;
		int nearResolveUp = 0;
		int mid = 0;
		int far = 0;
		int puffs = 0;
		for (int tick = 0; tick < SoulAscensionLook.MOTE_LIFETIME; tick++) {
			near += SoulAscensionLook.emitsMote(tick, false, Lod.NEAR) ? 1 : 0;
			nearResolveUp += SoulAscensionLook.emitsMote(tick, true, Lod.NEAR) ? 1 : 0;
			mid += SoulAscensionLook.emitsMote(tick, false, Lod.MID) ? 1 : 0;
			far += SoulAscensionLook.emitsMote(tick, true, Lod.FAR) ? 1 : 0;
		}
		for (int tick = 0; tick < SoulAscensionLook.PUFF_LIFETIME; tick++) {
			puffs += SoulAscensionLook.emitsPuff(tick, 1.0F, Lod.NEAR) ? 1 : 0;
		}
		check(helper, near == 6 && nearResolveUp == 12 && mid == 3 && far == 0 && puffs == 3
				&& Lod.of(10.0D) == Lod.NEAR && Lod.of(40.0D) == Lod.MID && Lod.of(100.0D) == Lod.FAR,
				"Motes alive at once near, near in the resolve-up, at middle distance, far: " + near + ", " + nearResolveUp
						+ ", " + mid + ", " + far + "; cloud wisps: " + puffs + "; expected 6, 12, 3, 0 and 3");

		// a client that tracks the soul late, after it rose and its body moved, has the ground where the soul left it
		ServerLevel level = helper.getLevel();
		Cow origin = EntityType.COW.create(level);
		helper.assertTrue(origin != null, "Fixture: could not create the cow");
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		origin.setNoAi(true);
		origin.setNoGravity(true);
		origin.moveTo(pos.x, pos.y, pos.z, 0, 0);
		helper.assertTrue(level.addFreshEntity(origin), "Fixture: could not add the cow");
		origin.setHealth(0.0F);
		SoulEntity soul = new SoulEntity(level, origin, 200);
		helper.assertTrue(level.addFreshEntity(soul), "Fixture: could not add the soul");
		helper.runAfterDelay(10, () -> {
			try {
				origin.setPos(pos.x, pos.y + 3.0D, pos.z);
				SoulEntity late = tracked(helper, soul);
				AABB box = late.getBoundingBoxForCulling();
				check(helper, soul.getY() - pos.y > 0.3D && Math.abs(late.getAnchorY() - pos.y) < 1.0E-6D
						&& box.minY <= pos.y - 1.0D + 1.0E-6D && box.maxY >= pos.y + 13.5D - 1.0E-6D,
						"A client that tracks the soul once it rose to " + soul.getY() + " has the ground at "
								+ late.getAnchorY() + " (the cow died at " + pos.y + ", lies at " + origin.getY()
								+ ") and draws the ascension within " + box + "; it must reach from a block under the"
								+ " ground to three over the crown");
			}
			finally {
				soul.discard();
				origin.discard();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void goldenAscensionHangsUnderItsCeiling(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos ground = helper.absolutePos(new BlockPos(1, 1, 1));
		double x = ground.getX() + 0.5D;
		double z = ground.getZ() + 0.5D;
		double anchor = ground.getY();
		double reach = SoulAscensionLook.cloudHeight(200) + 1.0D;
		BlockPos low = ground.above(3);
		BlockPos high = ground.above(8);
		try {
			check(helper, SoulAscensionLook.ceilingHeight(level, x, anchor, z, reach) == Double.POSITIVE_INFINITY,
					"Fixture: something over the test cell stops the light: "
							+ SoulAscensionLook.ceilingHeight(level, x, anchor, z, reach));
			level.setBlockAndUpdate(low, Blocks.GLASS.defaultBlockState());
			Site glass = SoulAscensionLook.site(SoulAscensionLook.ceilingHeight(level, x, anchor, z, reach), 200, false, 1.0F);
			level.setBlockAndUpdate(low, Blocks.STONE.defaultBlockState());
			double lowCeiling = SoulAscensionLook.ceilingHeight(level, x, anchor, z, reach);
			Site tunnel = SoulAscensionLook.site(lowCeiling, 200, false, 1.0F);
			level.setBlockAndUpdate(low, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(high, Blocks.STONE.defaultBlockState());
			double highCeiling = SoulAscensionLook.ceilingHeight(level, x, anchor, z, reach);
			Site hall = SoulAscensionLook.site(highCeiling, 200, false, 1.0F);
			check(helper, glass.mode() == Mode.OPEN_SKY && Math.abs(glass.cloudHeight() - 10.5D) < 1.0E-9D,
					"Under glass the crown is " + glass + "; light passes glass, so it hangs in the open sky");
			check(helper, lowCeiling == 3.0D && tunnel.mode() == Mode.LOW_CEILING
					&& Math.abs(tunnel.cloudHeight() - 2.7D) < 1.0E-6D,
					"Under stone 3 blocks up the ceiling is " + lowCeiling + " and the crown " + tunnel
							+ "; expected the small crown just under it, at 2.7");
			check(helper, highCeiling == 8.0D && hall.mode() == Mode.UNDER_CEILING
					&& Math.abs(hall.cloudHeight() - 7.4D) < 1.0E-6D,
					"Under stone 8 blocks up the ceiling is " + highCeiling + " and the crown " + hall
							+ "; expected the full crown hanging under it, at 7.4");
		}
		finally {
			level.setBlockAndUpdate(low, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(high, Blocks.AIR.defaultBlockState());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulParticleBudgetHoldsItsCaps(GameTestHelper helper) {
		SoulParticleBudget soul = new SoulParticleBudget(SoulAscensionLook.SOUL_PARTICLE_CAP);
		long start = 1000L;
		int taken = 0;
		while (soul.hasRoom(start) && taken < 100) {
			soul.add(start, taken < 10 ? SoulAscensionLook.PUFF_LIFETIME : SoulAscensionLook.MOTE_LIFETIME);
			taken++;
		}
		check(helper, taken == 30 && !soul.hasRoom(start + SoulAscensionLook.MOTE_LIFETIME - 1),
				"A soul took " + taken + " particles at once and has room " + (SoulAscensionLook.MOTE_LIFETIME - 1)
						+ " ticks later: " + soul.hasRoom(start + SoulAscensionLook.MOTE_LIFETIME - 1) + "; expected 30 and none");
		check(helper, soul.live(start + SoulAscensionLook.MOTE_LIFETIME) == 10
				&& soul.live(start + SoulAscensionLook.PUFF_LIFETIME) == 0,
				"Particles alive when the motes ended and when the wisps ended: "
						+ soul.live(start + SoulAscensionLook.MOTE_LIFETIME) + ", "
						+ soul.live(start + SoulAscensionLook.PUFF_LIFETIME) + "; expected 10 and 0");

		SoulParticleBudget steady = new SoulParticleBudget(SoulAscensionLook.SOUL_MOTE_CAP);
		int most = 0;
		for (long tick = 0; tick < 300; tick++) {
			if (steady.hasRoom(tick)) {
				steady.add(tick, SoulAscensionLook.MOTE_LIFETIME);
			}
			most = Math.max(most, steady.live(tick));
		}
		check(helper, most == 24 && steady.live(299) == 24 && steady.live(10_000L) == 0,
				"A mote a tick keeps " + most + " alive at most, " + steady.live(299) + " at the end and "
						+ steady.live(10_000L) + " long after; expected 24, 24 and 0");

		SoulParticleBudget all = new SoulParticleBudget(SoulAscensionLook.GLOBAL_PARTICLE_CAP);
		int accepted = 0;
		for (int souls = 0; souls < 5; souls++) {
			for (int i = 0; i < SoulAscensionLook.SOUL_PARTICLE_CAP; i++) {
				if (all.hasRoom(start)) {
					all.add(start, SoulAscensionLook.MOTE_LIFETIME);
					accepted++;
				}
			}
		}
		check(helper, accepted == 120 && all.live(start - 50L) == 0,
				"Five full souls put " + accepted + " particles into the world, at most 120; after the clock went back "
						+ all.live(start - 50L) + " are counted");
		helper.succeed();
	}

	private static boolean takesSoul(LivingEntity victim, DamageSource source) {
		return SoulAscensionSuppressionProviders.isSuppressed(
				new SoulAscensionQuery(victim, StandPower.get(victim), source, null));
	}

	private static synchronized void registerTestProvider() {
		if (!providerRegistered) {
			SoulAscensionSuppressionProviders.register(TEST_PROVIDER,
					query -> PLUNDERED.contains(query.victim().getUUID()));
			providerRegistered = true;
		}
	}

	private static synchronized void registerTestVessel() {
		if (!vesselRegistered) {
			SinnerVessels.register(TEST_VESSEL, 0, (player, victim) ->
					player.getUUID().equals(VESSEL_KILLER) ? player.getInventory().getItem(0) : ItemStack.EMPTY);
			vesselRegistered = true;
		}
	}

	// damage of a type in the suppression tag, which the core alone leaves empty
	private static DamageSource soulTaking(ServerLevel level) {
		return new DamageSource(level.damageSources().generic().typeHolder()) {
			@Override
			public boolean is(TagKey<DamageType> tag) {
				return SoulAscensionSuppressionProviders.DAMAGE_TAG.equals(tag) || super.is(tag);
			}
		};
	}

	private static void check(GameTestHelper helper, boolean ok, String message) {
		helper.assertTrue(ok, message);
	}

	// what a client makes of a soul it begins to track
	private static SoulEntity tracked(GameTestHelper helper, SoulEntity soul) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			soul.writeSpawnData(buf);
			SoulEntity seen = new SoulEntity(ModEntityTypes.SOUL.get(), helper.getLevel());
			// the add-entity packet places the entity before its spawn data arrives
			seen.setPos(soul.getX(), soul.getY(), soul.getZ());
			seen.readSpawnData(buf);
			return seen;
		}
		finally {
			buf.release();
		}
	}

	// a Stand user whose soul can ascend, dying through the core's death handler
	private static final class Victim {
		final GameTestHelper helper;
		final CapturingPlayer player;
		final StandPower power;

		Victim(GameTestHelper helper, BlockPos at) {
			this.helper = helper;
			player = new CapturingPlayer(helper.getLevel());
			power = PowerClass.STAND.attachGet(player);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(at));
			player.moveTo(pos.x, pos.y, pos.z, 0, 0);
			player.setGameMode(GameType.SURVIVAL);
			power.setStand(ModStands.STAR_PLATINUM.get());
			power.setResolveLevel(1);
			power.syncToPlayer(player);
			helper.assertTrue(power.canSpawnSoulOnDeath() && power.willSoulSpawn(),
					"Fixture: the Stand user's soul cannot spawn");
		}

		void dies(DamageSource source) {
			player.failedSpawnPackets.clear();
			player.setHealth(0.0F);
			EventHandler.onLivingDeath(new LivingDeathEvent(player, source));
		}

		List<SoulEntity> souls() {
			return helper.getLevel().getEntitiesOfClass(SoulEntity.class, player.getBoundingBox().inflate(16.0D),
					soul -> soul.isAlive() && soul.getOriginEntity() == player);
		}

		void expectNoSoul(GameTestHelper helper, String death) {
			check(helper, souls().isEmpty(), "A death by " + death + " spawned " + souls().size() + " souls; it takes the soul");
			check(helper, player.failedSpawnPackets.equals(List.of(true)) && !power.willSoulSpawn(),
					"After a death by " + death + " the client heard " + player.failedSpawnPackets
							+ " and the server's soul flag is " + power.willSoulSpawn() + "; the client must hear once that no"
							+ " soul comes, and the server keep its flag false so that the next life sends it again");
		}

		void close() {
			for (SoulEntity soul : souls()) {
				soul.discard();
			}
			for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class,
					player.getBoundingBox().inflate(4.0D))) {
				item.discard();
			}
			power.setStand(null);
			player.getAdvancements().stopListening();
			player.discard();
			player.channel.finishAndReleaseAll();
		}
	}

	// a server player whose connection keeps the failed-spawn flag of every SoulSpawnPacket sent to it
	private static final class CapturingPlayer extends FakePlayer {
		final List<Boolean> failedSpawnPackets = new ArrayList<>();
		final EmbeddedChannel channel;

		CapturingPlayer(ServerLevel level) {
			super(level, new GameProfile(UUID.randomUUID(), "soul-suppression-test"));
			Connection network = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(network);
			connection = new RecordingConnection(level, this, network);
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final List<Boolean> sink;

		RecordingConnection(ServerLevel level, CapturingPlayer player, Connection network) {
			super(level.getServer(), network, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
			sink = player.failedSpawnPackets;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			if (sink != null && packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof SoulSpawnPacket soulSpawn) {
				sink.add(soulSpawn.failedSpawnPacket());
			}
		}
	}
}
