package rotp.core.gametest;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.impl.stands._entitybase.StandEntityGrabThrowAbility;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FrozenGrabThrowGameTests {

	private FrozenGrabThrowGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void frozenGrabRelocatesAnchorAndPlainReleasePreservesPendingMomentum(GameTestHelper helper) {
		for (boolean originalNoAi : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, "anchor_" + originalNoAi)) {
				f.target.setNoAi(originalNoAi);
				Vec3 originalMotion = new Vec3(0.4, 0.2, -0.1);
				f.target.setDeltaMovement(originalMotion);
				f.target.fallDistance = 7;
				int stop = f.stop();
				Vec3 original = f.target.position();
				f.grab();
				Vec3 held = f.target.position();
				helper.assertTrue(held.distanceToSqr(original) > 0.1, "Grab did not relocate the frozen target");
				f.frozenTick();
				f.assertPosition(held, "Frozen tick restored the pre-grab anchor");
				f.assertMotion(originalMotion, "Carrying erased the frozen target's waiting motion");
				Vec3 stackedMotion = originalMotion.add(-0.3, 0.2, 0.8);
				f.target.setDeltaMovement(stackedMotion);
				f.stand.setPos(f.stand.position().add(1.5, 0.5, 0));
				f.targetGrab.setGrabbedPos();
				held = f.target.position();
				f.state.reconcileFrozenEntity(f.target);
				f.assertPosition(held, "Reconciliation lost the relocated grip anchor");
				f.standGrab.setGrabTarget(null);
				f.frozenTick();
				f.assertPosition(held, "A plain release moved before time resumed");
				f.assertMotion(stackedMotion, "A plain release erased accumulated motion");
				f.resume(stop);
				f.assertPosition(held, "Plain release snapped back after resume");
				f.assertMotion(stackedMotion, "Plain release did not preserve the pending motion through resume");
				helper.assertTrue(f.target.fallDistance == 0 && f.target.isNoAi() == originalNoAi,
						"Grab relocation did not preserve the original AI state or clear fall distance");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void frozenThrowResumesOnceWithCollisionImpact(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "resume")) {
			Vec3 waitingMotion = new Vec3(-0.25, 0.1, 0.2);
			f.target.setDeltaMovement(waitingMotion);
			int stop = f.stop();
			f.grab();
			Vec3 earlierGrip = f.target.position();
			f.stand.setPos(f.stand.position().add(2, 0, 0));
			Vec3 expectedMotion = f.throwTarget();
			Vec3 release = f.target.position();
			helper.assertTrue(release.distanceToSqr(earlierGrip) > 1,
					"Throw release did not capture the final authoritative grip position");
			f.assertDeferred(waitingMotion);
			for (int tick = 0; tick < 3; tick++) {
				f.frozenTick();
				f.assertPosition(release, "Queued throw moved or snapped back while frozen");
				f.assertDeferred(waitingMotion);
			}
			f.resume(stop);
			f.assertMotion(expectedMotion, "Resume lost the throw vector");
			f.assertPosition(release, "Resume changed the release position before flight");
			f.assertImpact();
			helper.assertTrue(!f.target.isNoAi(), "Resume lost the target's original AI state");
			f.target.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
			f.assertImpact();
			Vec3 laterMotion = expectedMotion.scale(0.5);
			f.target.setDeltaMovement(laterMotion);
			f.target.hurtMarked = false;
			f.state.reconcileFrozenEntity(f.target);
			f.state.removeInstance(stop);
			f.assertMotion(laterMotion, "Throw callback ran more than once");
			helper.assertTrue(!f.target.hurtMarked, "Duplicate resume resynchronized the old throw");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void normalTimeGrabThrowRemainsImmediate(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "normal")) {
			helper.assertTrue(!f.state.shouldFreeze(f.target), "Normal-time control is frozen");
			f.grab();
			Vec3 release = f.target.position();
			Vec3 expectedMotion = f.throwTarget();
			f.assertMotion(expectedMotion, "Normal-time throw was delayed");
			f.assertPosition(release, "Normal-time throw changed its release position");
			f.assertImpact();
			helper.assertTrue(f.standGrab.getGrabbedEntity() == null && !f.targetGrab.isGrabbed(),
					"Normal-time throw did not release both sides of the grab");
		}
		helper.succeed();
	}

	/**
	 * A thrown body that cannot move stays armed and probes its path each tick; the thrower's own Stand standing in that
	 * path must not take the hit and pass its knockback on to the thrower.
	 */
	@GameTest(template = "empty", timeoutTicks = 80)
	public static void stuckThrownBodyDoesNotLaunchTheThrowerThroughTheirOwnStand(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "stuck_own_stand")) {
			f.target.setNoAi(true);
			f.stand.setYRot(0);
			f.stand.setYHeadRot(0);
			f.stand.setYBodyRot(0);
			f.stand.setXRot(0);
			f.grab();
			Vec3 throwVec = f.throwTarget();
			f.assertImpact();
			helper.assertTrue(throwVec.z > 1.9 && Math.abs(throwVec.x) < 1E-6 && Math.abs(throwVec.y) < 1E-6,
					"The throw did not go straight along +z: " + throwVec);
			AABB widened = f.target.getBoundingBox().inflate(0.25);
			f.stand.setPos(f.target.getX(), f.target.getY(), widened.maxZ + 0.05 + f.stand.getBbWidth() / 2);
			helper.assertTrue(!f.stand.getBoundingBox().intersects(widened)
					&& f.stand.getBoundingBox().intersects(widened.expandTowards(throwVec)),
					"The Stand is not just past the thrown body's widened box, in its path");
			f.user.setDeltaMovement(Vec3.ZERO);
			f.user.hurtMarked = false;
			f.impact.tick();
			f.impact.tick();
			helper.assertTrue(f.user.getDeltaMovement().lengthSqr() < 1E-10 && !f.user.hurtMarked,
					"The stuck thrown body launched the thrower through their own Stand: " + f.user.getDeltaMovement()
					+ ", hurtMarked " + f.user.hurtMarked);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void deferredGrabThrowDealsOneNativeWallImpactOnThaw(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "native_collision")) {
			f.stand.setYRot(-90);
			f.stand.setYHeadRot(-90);
			f.stand.setYBodyRot(-90);
			f.stand.setXRot(0);
			int stop = f.stopForCarry();
			f.grab();
			Vec3 throwVec = f.throwTarget();
			Vec3 release = f.target.position();
			float health = f.target.getHealth();
			List<Float> wallHits = new ArrayList<>();
			Consumer<LivingDamageEvent.Post> recordWallHit = event -> {
				if (event.getEntity() == f.target && event.getSource().is(DamageTypes.FLY_INTO_WALL)) {
					wallHits.add(f.target.getHealth());
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, recordWallHit);
			try {
				BlockPos wall = BlockPos.containing(release).east(2);
				withWall(helper, wall, Blocks.BEDROCK.defaultBlockState(), () -> {
					f.frozenTick();
					f.assertPosition(release, "The target moved toward a wall while its throw was deferred");
					helper.assertTrue(f.target.getHealth() == health && wallHits.isEmpty(),
							"A deferred throw damaged the target before its thaw");
					f.resume(stop);
					f.assertMotion(throwVec, "Native wall collision did not start with the thawed throw vector");
					f.target.move(MoverType.SELF, f.target.getDeltaMovement());
					float afterImpact = f.target.getHealth();
					helper.assertTrue(f.target.getX() > release.x && f.target.getBoundingBox().maxX <= wall.getX() + 1.0E-6
							&& afterImpact < health && wallHits.size() == 1 && !f.impact.isActive(),
							"The resumed throw did not cause exactly one native wall impact: health " + health + " -> "
									+ afterImpact + ", wall hits " + wallHits.size());
					f.state.reconcileFrozenEntity(f.target);
					f.target.move(MoverType.SELF, throwVec);
					helper.assertTrue(f.target.getHealth() == afterImpact && wallHits.size() == 1,
							"A later native move repeated the thawed throw impact");
				});
			}
			finally {
				NeoForge.EVENT_BUS.unregister(recordWallHit);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void regrabThenReleaseCancelsQueuedThrow(GameTestHelper helper) {
		for (boolean releaseAgain : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, "regrab_release_" + releaseAgain)) {
				int stop = f.stop();
				f.grab();
				f.throwTarget();
				f.grab();
				if (releaseAgain) f.standGrab.setGrabTarget(null);
				f.resume(stop);
				f.assertMotion(Vec3.ZERO, "Second grab replayed the first throw");
				helper.assertTrue(!f.impact.isActive() && !f.target.hurtMarked,
						"Canceled throw restored collision impact or sent throw motion");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void regrabKeepsOnlyTheLatestThrow(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "regrab_throw")) {
			int stop = f.stop();
			f.grab();
			Vec3 firstMotion = f.throwTarget();
			f.grab();
			f.stand.setYRot(f.stand.getYRot() + 90);
			Vec3 latestMotion = f.throwTarget();
			helper.assertTrue(firstMotion.distanceToSqr(latestMotion) > 1, "Regrab control used identical throws");
			f.resume(stop);
			f.assertMotion(latestMotion, "Regrab discarded the valid latest throw");
			f.assertImpact();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void deadOrRemovedTargetDoesNotResumeQueuedThrow(GameTestHelper helper) {
		for (boolean remove : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, "invalid_" + remove)) {
				int stop = f.stop();
				f.grab();
				f.throwTarget();
				if (remove) f.target.discard();
				else f.target.setHealth(0);
				f.resume(stop);
				f.assertMotion(Vec3.ZERO, "Dead or removed target received a queued throw");
				helper.assertTrue(!f.impact.isActive() && !f.target.hurtMarked,
						"Dead or removed target received throw impact or motion synchronization");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void overlappingStopsDeferThrowUntilTheLastResume(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "overlap")) {
			int first = f.stop();
			int second = f.stop();
			f.grab();
			Vec3 expectedMotion = f.throwTarget();
			Vec3 release = f.target.position();
			f.resume(first);
			f.frozenTick();
			f.assertDeferred();
			f.assertPosition(release, "Removing one overlapping stop changed the release anchor");
			f.resume(second);
			f.assertMotion(expectedMotion, "Final overlapping stop did not resume the throw");
			f.assertImpact();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void frozenGrabCannotCarryThroughAWallAndReleasePinsOnTheNearSide(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "carry_wall")) {
			int stop = f.stopForCarry();
			f.grab();
			Vec3 origin = f.target.position();
			BlockPos wall = BlockPos.containing(origin).east(2);
			List<BlockPos> blocks = new ArrayList<>();
			List<BlockState> before = new ArrayList<>();
			for (int y = -1; y <= 2; y++) {
				for (int z = -1; z <= 1; z++) {
					BlockPos pos = wall.offset(0, y, z);
					blocks.add(pos);
					before.add(helper.getLevel().getBlockState(pos));
					helper.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
				}
			}
			try {
				f.stand.setPos(f.stand.position().add(4, 0, 0));
				f.targetGrab.setGrabbedPos();
				helper.assertTrue(f.target.getBoundingBox().maxX <= wall.getX() + 1.0E-6,
						"Frozen carry passed through solid blocks");
				Vec3 release = f.target.position();
				Vec3 throwVec = f.throwTarget();
				f.frozenTick();
				f.assertPosition(release, "Frozen throw lost the collision-checked release anchor");
				f.assertDeferred();
				f.resume(stop);
				f.assertPosition(release, "Resume moved the target through the wall");
				f.assertMotion(throwVec, "Resume lost the waiting throw");
			}
			finally {
				for (int i = 0; i < blocks.size(); i++) {
					helper.getLevel().setBlockAndUpdate(blocks.get(i), before.get(i));
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void endingTheCarrierSegmentReleasesTheGripImmediately(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "carry_segment")) {
			int carrierStop = f.stopForCarry();
			int overlappingStop = f.stop(-1);
			f.grab();
			Vec3 held = f.target.position();
			f.resume(carrierStop);
			f.assertReleased("The grip survived the carrier's segment ending under another stop");
			f.frozenTick();
			f.assertPosition(held, "Ending the carrier's segment lost the victim's frozen anchor");
			f.resume(overlappingStop);
			f.assertMotion(Vec3.ZERO, "Ending a held grip created unintended motion");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void stoppedGripCannotCarryAnotherCasterThroughAWall(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL))) {
			Player mobile = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			try {
				f.startMobileGrab(mobile);
				LivingComponentGrab mobileGrab = mobile.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
				Vec3 held = mobile.position();
				BlockPos wall = BlockPos.containing(held).east(2);
				withWall(helper, wall, Blocks.STONE.defaultBlockState(), () -> {
					f.stand.setPos(f.stand.position().add(4, 0, 0));
					mobileGrab.setGrabbedPos();
					helper.assertTrue(mobile.getX() > held.x && mobile.getBoundingBox().maxX <= wall.getX() + 1.0E-6,
							"The stopped-time grip carried a moving caster through the wall");
				});
			}
			finally {
				f.standGrab.setGrabTarget(null);
				mobile.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void stoppedGripReleasesAnotherCasterWhenItsCarrierSegmentEnds(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL))) {
			Player mobile = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			try {
				int carrierStop = f.startMobileGrab(mobile);
				TimeStopState.Instance targetStop = TimeStopState.getMovementStop(mobile);
				Vec3 held = mobile.position();
				f.resume(carrierStop);
				helper.assertTrue(TimeStopState.getMovementStop(mobile) == targetStop && !f.state.shouldFreeze(mobile),
						"Ending the carrier's segment also ended the other caster's independent movement");
				helper.assertTrue(f.standGrab.getGrabbedEntity() == null && LivingComponentGrab.getEntityGrabbing(mobile) == null,
						"The moving caster remained grabbed after the carrier's segment ended");
				helper.assertTrue(mobile.position().distanceToSqr(held) < 1.0E-10 && mobile.getDeltaMovement().lengthSqr() < 1.0E-10,
						"Ending the carrier's segment displaced or launched the moving caster");
			}
			finally {
				f.standGrab.setGrabTarget(null);
				mobile.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void carrierDeathClearsFrozenGripAndPendingThrow(GameTestHelper helper) {
		for (boolean throwing : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, "carry_death_" + throwing)) {
				int stop = f.stopForCarry();
				f.grab();
				if (throwing) f.throwTarget();
				Vec3 held = f.target.position();
				f.user.setHealth(0);
				f.targetGrab.setGrabbedPos();
				f.assertReleased("A dead carrier kept the frozen grip");
				f.resume(stop);
				f.assertPosition(held, "Carrier death moved the target from its last pinned position");
				f.assertDeferred();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void carrierDismountClearsFrozenGripAndPendingThrow(GameTestHelper helper) {
		for (boolean throwing : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL))) {
				Boat boat = EntityType.BOAT.create(helper.getLevel());
				helper.assertTrue(boat != null, "Could not create the carrier's mount");
				boat.setPos(f.user.getX(), f.user.getY(), f.user.getZ() - 0.75);
				helper.assertTrue(helper.getLevel().addFreshEntity(boat) && f.user.startRiding(boat, true),
						"The carrier did not mount");
				try {
					int stop = f.stopForCarry();
					f.grab();
					if (throwing) f.throwTarget();
					Vec3 held = f.target.position();
					f.user.stopRiding();
					f.assertReleased("Dismount did not clear the frozen grip immediately");
					f.resume(stop);
					f.assertPosition(held, "Dismount moved the target from its last pinned position");
					f.assertDeferred();
				}
				finally {
					boat.discard();
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void aRewindClearsFrozenGripAndPendingThrowWithoutUndoingItsPosition(GameTestHelper helper) {
		for (boolean throwing : new boolean[] {false, true}) {
			try (Fixture f = new Fixture(helper, "carry_rewind_" + throwing)) {
				int stop = f.stopForCarry();
				f.grab();
				if (throwing) f.throwTarget();
				Vec3 restored = f.target.position().add(0, 0, 1.5);
				f.target.setPos(restored);
				helper.assertTrue(TimeStopState.repinOrReleaseOnServer(f.target), "The restored target must stay frozen");
				RewindAppliedEvent.post(f.user, helper.getLevel(), helper.getLevel().getGameTime(),
						f.target.getBoundingBox().inflate(2), JojoMod.resLoc("test_frozen_carry_rewind"));
				helper.assertTrue(f.state.getInstance(stop).isPresent(), "The control stop ended during rewind");
				f.assertReleased("Rewind left a stale grip after restoring the target");
				f.frozenTick();
				f.assertPosition(restored, "Stale grab state replaced the rewound freeze anchor");
				f.resume(stop);
				f.assertDeferred();
			}
		}
		try (Fixture f = new Fixture(helper, "carry_rewind_spared")) {
			f.stopForCarry();
			f.grab();
			RewindAppliedEvent.post(null, helper.getLevel(), helper.getLevel().getGameTime() - 1,
					f.target.getBoundingBox().inflate(2), JojoMod.resLoc("test_frozen_carry_rewind"), Set.of(),
					Set.of(f.user.getUUID()));
			helper.assertTrue(f.standGrab.getGrabbedEntity() == f.target && f.targetGrab.isGrabbed(),
					"A rewind that does not reach the user took the target out of the grip in which his stop holds it");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void stoppedItemPickupUsesVanillaInventoryAndKeepsTheRemainder(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "carry_pickup")) {
			FakePlayer frozenPlayer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FrozenPickup"));
			frozenPlayer.setGameMode(GameType.SURVIVAL);
			frozenPlayer.setPos(f.user.position());
			ItemEntity item = new ItemEntity(helper.getLevel(), f.user.getX(), f.user.getY(), f.user.getZ(),
					new ItemStack(Items.APPLE, 3));
			try {
				helper.assertTrue(helper.getLevel().addFreshEntity(frozenPlayer) && helper.getLevel().addFreshEntity(item),
						"Could not add the frozen player and item");
				f.user.getAbilities().instabuild = false;
				f.stopForCarry();
				helper.assertTrue(f.state.shouldFreeze(item) && f.state.shouldFreeze(frozenPlayer)
						&& !f.state.shouldFreeze(f.user), "Pickup fixture did not separate the frozen and moving actors");
				item.setPickUpDelay(0);
				item.playerTouch(frozenPlayer);
				helper.assertTrue(frozenPlayer.getInventory().countItem(Items.APPLE) == 0 && item.getItem().getCount() == 3,
						"A frozen player took a dropped stack");
				item.setPickUpDelay(2);
				item.playerTouch(f.user);
				helper.assertTrue(f.user.getInventory().countItem(Items.APPLE) == 0, "Pickup bypassed the vanilla delay");
				item.setPickUpDelay(0);
				item.setTarget(frozenPlayer.getUUID());
				item.playerTouch(f.user);
				helper.assertTrue(f.user.getInventory().countItem(Items.APPLE) == 0, "Pickup bypassed the vanilla owner");
				item.setTarget(null);
				for (int slot = 0; slot < f.user.getInventory().items.size(); slot++) {
					f.user.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
				}
				item.playerTouch(f.user);
				helper.assertTrue(!item.isRemoved() && item.getItem().getCount() == 3, "A full inventory lost the frozen stack");
				f.user.getInventory().setItem(0, new ItemStack(Items.APPLE, 63));
				item.playerTouch(f.user);
				f.user.setPos(f.user.position().add(1, 0, 0));
				helper.assertTrue(f.user.getInventory().countItem(Items.APPLE) == 64
						&& !item.isRemoved() && item.getItem().getCount() == 2,
						"Partial pickup failed to carry exactly one apple and leave two in the drop");
				f.user.setPos(item.position());
				f.user.getInventory().setItem(1, ItemStack.EMPTY);
				item.playerTouch(f.user);
				helper.assertTrue(item.isRemoved() && f.user.getInventory().countItem(Items.APPLE) == 66,
						"Final pickup failed to consume the drop exactly once");
			}
			finally {
				item.discard();
				frozenPlayer.discard();
			}
		}
		helper.succeed();
	}

	private static void withWall(GameTestHelper helper, BlockPos wall, BlockState material, Runnable action) {
		BlockPos upper = wall.above();
		BlockState previousLower = helper.getLevel().getBlockState(wall);
		BlockState previousUpper = helper.getLevel().getBlockState(upper);
		try {
			helper.getLevel().setBlockAndUpdate(wall, material);
			helper.getLevel().setBlockAndUpdate(upper, material);
			action.run();
		}
		finally {
			helper.getLevel().setBlockAndUpdate(upper, previousUpper);
			helper.getLevel().setBlockAndUpdate(wall, previousLower);
		}
	}

	private static final class Fixture implements AutoCloseable {
		private final GameTestHelper helper;
		private final Player user;
		private final StandType standType;
		private final StandPower power;
		private final StandEntity stand;
		private final LivingComponentAction component;
		private final Cow target;
		private final LivingComponentGrab standGrab;
		private final LivingComponentGrab targetGrab;
		private final KnockbackCollisionImpact impact;
		private final TimeStopState state;
		private final List<Integer> stops = new ArrayList<>();
		private int nextStopId;

		private Fixture(GameTestHelper helper, String name) {
			this(helper, fakeUser(helper, name));
		}

		private static Player fakeUser(GameTestHelper helper, String name) {
			String profileName = "FrozenGrab_" + name;
			return FakePlayerFactory.get(helper.getLevel(), new GameProfile(
					UUID.nameUUIDFromBytes(profileName.getBytes(StandardCharsets.US_ASCII)), profileName));
		}

		private Fixture(GameTestHelper helper, Player user) {
			this.helper = helper;
			this.user = user;
			Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(origin.x, origin.y, origin.z);
			user.getAbilities().instabuild = true;
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add frozen-grab player");
			power = PowerClass.STAND.attachGet(user);
			standType = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(standType != null, "Missing Star Platinum Stand type");
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant frozen-grab Stand");
			helper.assertTrue(standType.summon(user, power), "Could not summon frozen-grab Stand");
			stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Missing frozen-grab Stand entity");
			stand.moveTo(origin.x, origin.y, origin.z, 35, -15);
			stand.yBodyRot = stand.getYRot();
			component = LivingComponentAction.getComponent(stand);
			target = EntityType.COW.create(helper.getLevel());
			helper.assertTrue(target != null, "Could not create frozen-grab target");
			target.moveTo(origin.x, origin.y, origin.z + 2);
			helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not add frozen-grab target");
			standGrab = stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			targetGrab = target.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
			impact = KnockbackCollisionImpact.getHandler(target);
			state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
			nextStopId = -target.getId() * 4;
			power.setStamina(power.getMaxStamina());
		}

		private int stop() {
			return stop(user.getId());
		}

		private int stopForCarry() {
			user.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
			return stop();
		}

		private int stop(int ownerId) {
			int id = nextStopId--;
			helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(id, 200, 200,
					new ChunkPos(target.blockPosition()), 2, ownerId, "frozen_grab_test", ownerId, 0)),
					"Could not start frozen-grab time stop");
			stops.add(id);
			helper.assertTrue(state.shouldFreeze(target), "Grab victim did not freeze");
			return id;
		}

		private void resume(int id) {
			state.removeInstance(id);
			stops.remove(Integer.valueOf(id));
		}

		private void grab() {
			standGrab.setGrabTarget(target);
			targetGrab.setGrabbedPos();
			helper.assertTrue(targetGrab.isGrabbed(), "Could not grab target");
		}

		private int startMobileGrab(Player mobile) {
			user.getAbilities().instabuild = false;
			mobile.setPos(stand.position().add(0, 0, 1.5));
			helper.assertTrue(helper.getLevel().addFreshEntity(mobile), "Could not track the second Survival caster");
			mobile.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
			int carrierStop = stopForCarry();
			int targetStop = stop(mobile.getId());
			TimeStopState.Instance carrierMovement = TimeStopState.getMovementStop(user);
			TimeStopState.Instance targetMovement = TimeStopState.getMovementStop(mobile);
			helper.assertTrue(!user.isCreative() && !mobile.isCreative() && !state.shouldFreeze(mobile)
					&& carrierMovement != null && carrierMovement.id() == carrierStop
					&& targetMovement != null && targetMovement.id() == targetStop,
					"The overlapping stops did not give each Survival caster their own movement permission");
			target.discard();
			stand.lookAt(EntityAnchorArgument.Anchor.EYES, mobile.getBoundingBox().getCenter());
			stand.setYHeadRot(stand.getYRot());
			stand.setYBodyRot(stand.getYRot());
			Ability ability = power.getAbility("grab");
			helper.assertTrue(ability instanceof EntityActionType, "Missing the production grab action");
			EntityActionInstance grab = ((EntityActionType) ability).initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			component.setAction(grab, user, SyncType.NO_SYNC);
			grab.actionPerformStart();
			helper.assertTrue(standGrab.getGrabbedEntity() == mobile && LivingComponentGrab.getEntityGrabbing(mobile) == stand,
					"The native grab did not take the second Survival caster");
			mobile.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabbedPos();
			return carrierStop;
		}

		private Vec3 throwTarget() {
			Ability ability = power.getAbility("grab_throw");
			helper.assertTrue(ability instanceof EntityActionType, "Missing grab-throw production action");
			EntityActionInstance action = ((EntityActionType) ability)
					.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			helper.assertTrue(action instanceof StandEntityGrabThrowAbility.StandEntityGrabThrow,
					"Grab-throw fixture resolved the wrong production action");
			component.setAction(action, user, SyncType.NO_SYNC);
			Vec3 throwVec = stand.getLookAngle().scale(2);
			target.hurtMarked = false;
			action.actionPerformEnd();
			helper.assertTrue(!targetGrab.isGrabbed() && standGrab.getGrabbedEntity() == null,
					"Production grab throw did not release the target");
			return throwVec;
		}

		private void frozenTick() {
			helper.assertTrue(state.interruptTickEarly(target), "Frozen target gained ticking permission");
			target.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
			state.reconcileFrozenEntity(target);
		}

		private void assertDeferred() {
			assertDeferred(Vec3.ZERO);
		}

		private void assertDeferred(Vec3 waitingMotion) {
			assertMotion(waitingMotion, "Throw changed the waiting motion before time resumed");
			helper.assertTrue(!target.hurtMarked && !impact.isActive(),
					"Throw armed motion synchronization or collision impact while frozen");
		}

		private void assertReleased(String message) {
			helper.assertTrue(standGrab.getGrabbedEntity() == null && LivingComponentGrab.getEntityGrabbing(target) == null,
					message);
		}

		private void assertImpact() {
			helper.assertTrue(target.hurtMarked && impact.isActive() && impact.getKnockbackImpactStrength() > 0,
					"Resumed throw lost motion synchronization or collision impact");
			float expected = Math.max(Math.min((float) StandStatFormulas.ordinaryPower(stand.getAttackDamage()) * 0.175F, 10) - 0.5F, 0);
			float actual = impact.serializeNBT(helper.getLevel().registryAccess()).getFloat("ExplosionRadius");
			helper.assertTrue(Math.abs(actual - expected) < 0.0001F, "Throw lost its collision explosion metadata");
		}

		private void assertPosition(Vec3 expected, String message) {
			helper.assertTrue(target.position().distanceToSqr(expected) < 1E-10, message);
		}

		private void assertMotion(Vec3 expected, String message) {
			helper.assertTrue(target.getDeltaMovement().distanceToSqr(expected) < 1E-10, message);
		}

		@Override
		public void close() {
			standGrab.setGrabTarget(null);
			target.discard();
			for (int id : stops) state.removeInstance(id);
			if (power.isSummoned()) standType.forceUnsummon(user, power);
			user.discard();
		}
	}
}
