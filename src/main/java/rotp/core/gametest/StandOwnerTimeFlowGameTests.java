package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.LevelTickAccess;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeFlowFields.Field;
import rotp.core.api.time.TimeFlowFields.Scope;
import rotp.core.api.time.TimeFlowFields.Thought;
import rotp.core.api.time.TimeFlowFields.ThoughtStage;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.entity.HamonZoomPunchEntity;
import rotp.core.impl.stands.hierophant.HGBarrierEntity;
import rotp.core.impl.stands.starplatinum.SPStarFingerEntity;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandOwnerTimeFlowGameTests {
	private static final String BATCH = "stand_owner_time_flow";
	private static final String COOLDOWN = "gametest_owner_time_cooldown";
	private static final float AREA_RATE = 0.25F;
	private static final float THOUGHT_RATE = 0.025F;
	private static final ResourceLocation PART_TICK_PROVIDER = JojoMod.resLoc("gametest_stand_part_ticks");
	private static final String PART_TICK_TAG = "gametest_stand_part_ticks";
	private static final AtomicBoolean PART_TICKS_REGISTERED = new AtomicBoolean();
	private static final Vec3 TRAVEL = new Vec3(0.125D, 0.0D, 0.0D);
	private static final List<ThoughtStage> MIH_STAGES = List.of(new ThoughtStage(0.20F, 0.5F),
			new ThoughtStage(0.40F, 0.25F), new ThoughtStage(0.60F, 0.125F),
			new ThoughtStage(0.80F, 0.0625F), new ThoughtStage(0.95F, THOUGHT_RATE));

	private StandOwnerTimeFlowGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void areaUsesEachOwnersUuidForStandActionsTravelAndCooldown(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor affected = fixture.summon(fixture.origin.add(0, 0, -3));
		Actor caster = fixture.summon(fixture.origin.add(0, 0, 3));
		park(affected);
		park(caster);
		PulseAction affectedAction = pulseAction(helper, affected);
		PulseAction casterAction = pulseAction(helper, caster);
		affected.power().restoreAbilityCooldown(COOLDOWN, 24);
		caster.power().restoreAbilityCooldown(COOLDOWN, 24);
		Vec3 affectedStart = affected.stand().position();
		Vec3 casterStart = caster.stand().position();
		int affectedAge = affected.stand().tickCount;
		int casterAge = caster.stand().tickCount;

		// All four entities occupy the same scoped chunk. Looking at either Stand UUID gives the opposite answer.
		Set<UUID> affectedIds = Set.of(affected.user().getUUID(), caster.stand().getUUID());
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_area"), fixture.area(), AREA_RATE,
				entity -> affectedIds.contains(entity.getUUID())));
		helper.assertTrue(affected.user().chunkPosition().equals(fixture.chunk)
				&& caster.user().chunkPosition().equals(fixture.chunk)
				&& affected.stand().chunkPosition().equals(fixture.chunk)
				&& caster.stand().chunkPosition().equals(fixture.chunk)
				&& TimeFlowFields.entityRate(affected.user()) == AREA_RATE
				&& Float.isNaN(TimeFlowFields.entityRate(caster.user())), "Fixture: owner UUID exemptions disagreed with the area");
		helper.assertTrue(TimeFlowEntitySync.rateFor(affected.stand()) == 1.0F && TimeFlowEntitySync.rateFor(caster.stand()) == 1.0F,
				"A linked Stand's clients were told a rate for its whole ticks: it ticks every tick and paces itself");

		for (int tick = 0; tick < 8; tick++) {
			fixture.level.tickNonPassenger(affected.user());
			fixture.level.tickNonPassenger(caster.user());
			travelTick(fixture.level, affected.stand());
			travelTick(fixture.level, caster.stand());
		}
		helper.assertTrue(affectedAction.pulses == 2 && casterAction.pulses == 8,
				"Expected 2 affected and 8 exempt Stand action pulses, got "
						+ affectedAction.pulses + " and " + casterAction.pulses);
		helper.assertTrue(affected.stand().tickCount - affectedAge == 8 && caster.stand().tickCount - casterAge == 8,
				"Both linked Stands must still run one lifecycle tick per server tick");
		helper.assertTrue(affected.power().getAbilityCooldown(COOLDOWN) == 22
				&& caster.power().getAbilityCooldown(COOLDOWN) == 16, "Expected 2 affected and 8 exempt cooldown steps");
		assertTravel(helper, affected.stand(), affectedStart, TRAVEL.scale(2), "Affected Stand");
		assertTravel(helper, caster.stand(), casterStart, TRAVEL.scale(8), "Exempt caster's Stand");
		helper.assertTrue(TimeFlowFields.entityRate(affected.stand()) == AREA_RATE
				&& Float.isNaN(TimeFlowFields.entityRate(caster.stand())), "Field queries for linked Stands must use their owners");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void areaSlowsSwingsFromTheRegisteredStarPlatinumBarrage(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor affected = fixture.summon(fixture.origin.add(0, 0, -3));
		Actor caster = fixture.summon(fixture.origin.add(0, 0, 3));
		StandEntityBarrage affectedBarrage = startBarrage(helper, affected);
		StandEntityBarrage casterBarrage = startBarrage(helper, caster);
		Set<UUID> affectedIds = Set.of(affected.user().getUUID(), caster.stand().getUUID());
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_barrage"), fixture.area(), AREA_RATE,
				entity -> affectedIds.contains(entity.getUUID())));

		float affectedStart = affectedBarrage.getPhaseTick();
		float casterStart = casterBarrage.getPhaseTick();
		int affectedSwings = 0;
		int casterSwings = 0;
		for (int tick = 0; tick < 8; tick++) {
			affectedSwings += tickBarrage(fixture.level, affected.stand(), affectedBarrage);
			casterSwings += tickBarrage(fixture.level, caster.stand(), casterBarrage);
		}
		helper.assertTrue(affectedBarrage.getPhase() == ActionPhase.PERFORM && casterBarrage.getPhase() == ActionPhase.PERFORM
				&& affectedBarrage.getPhaseTick() - affectedStart == 2 && casterBarrage.getPhaseTick() - casterStart == 8,
				"The registered barrages must still be held at 2 affected and 8 exempt PERFORM ticks");
		helper.assertTrue(affectedSwings == 2 && casterSwings == 8,
				"Expected 2 affected and 8 exempt native barrage swings, got " + affectedSwings + " and " + casterSwings);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void standActionUsesItsMobOwnersBeingRateAcrossTheAreaBoundary(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summonForMob(new Vec3(fixture.chunk.getMaxBlockX() + 0.5D, fixture.origin.y, fixture.origin.z));
		park(actor);
		actor.stand().setPos(actor.user().position().add(0.75D, 0, 0));
		helper.assertTrue(actor.user().chunkPosition().equals(fixture.chunk)
				&& !actor.stand().chunkPosition().equals(fixture.chunk), "Fixture: the Stand did not cross the area boundary");
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_boundary"), fixture.area(), AREA_RATE,
				entity -> entity == actor.user() || entity == actor.stand()));
		PulseAction action = pulseAction(helper, actor);
		for (int tick = 0; tick < 4; tick++) {
			fixture.level.tickNonPassenger(actor.stand());
		}
		helper.assertTrue(action.pulses == 1 && !actor.stand().chunkPosition().equals(fixture.chunk),
				"A Stand outside the area must use its mob owner's BEING rate inside it, pulses: " + action.pulses);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_owner_time_flow_thought", timeoutTicks = 60)
	public static void finalThoughtStageSlowsAnotherOwnersStandToOneFortieth(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		ServerPlayer trigger = fixture.thoughtTrigger();
		Actor affected = fixture.summon(fixture.origin.add(0, 0, -3));
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_thought"), fixture.area(), 4.0F,
				entity -> entity == trigger, new Thought(trigger.getUUID(), 0.95F, MIH_STAGES, entity -> entity == affected.user())));

		helper.runAfterDelay(12, () -> {
			helper.assertTrue(trigger.getUUID().equals(TimeFlowFields.activeThoughtTrigger(fixture.level.getServer()))
					&& TimeFlowFields.entityRate(affected.user()) == THOUGHT_RATE,
					"Fixture: ten still samples did not activate the final thought stage for the affected owner");
			park(affected);
			PulseAction action = pulseAction(helper, affected);
			Vec3 start = affected.stand().position();
			int oldAge = affected.stand().tickCount;
			// Forty-eight samples leave the first pulse away from the floating-point boundary at tick forty.
			for (int tick = 0; tick < 48; tick++) {
				travelTick(fixture.level, affected.stand());
			}
			helper.assertTrue(action.pulses == 1 && affected.stand().tickCount - oldAge == 48,
					"Final thought stage should leave one action pulse over 48 lifecycle ticks, got " + action.pulses);
			assertTravel(helper, affected.stand(), start, TRAVEL.scale(48 * THOUGHT_RATE), "Stand in the final thought stage");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void stoppedTimePausesStandTravelAndItsFractionalActionClock(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summon(fixture.origin);
		park(actor);
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_stopped"), fixture.area(), AREA_RATE,
				entity -> entity == actor.user()));
		PulseAction action = pulseAction(helper, actor);
		travelTick(fixture.level, actor.stand());
		travelTick(fixture.level, actor.stand());
		helper.assertTrue(action.pulses == 0, "Fixture: a quarter-rate action fired before building a full step");
		Vec3 stoppedAt = actor.stand().position();
		int age = actor.stand().tickCount;
		GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, fixture.chunk, 1, 40);
		try {
			helper.assertTrue(stop.isActive() && TimeStopState.shouldFreezeOnServer(actor.stand()),
					"Fixture: stopped time did not cover the linked Stand");
			for (int tick = 0; tick < 8; tick++) {
				travelTick(fixture.level, actor.stand());
			}
			// The NeoForge pre-hook also ticks frozen data explicitly when it cancels the entity.
			// Exercise both real entry points before resuming the fractional clock.
			for (int tick = 0; tick < 4; tick++) {
				helper.assertTrue(EventHooks.fireEntityTickPre(actor.stand()).isCanceled(), "Expected a canceled Stand tick in stopped time");
			}
			helper.assertTrue(action.pulses == 0 && actor.stand().getCurStandAction() == action
					&& actor.stand().tickCount == age && actor.stand().position().equals(stoppedAt),
					"The linked Stand's movement or running action advanced in stopped time");
		}
		finally {
			stop.release();
		}
		travelTick(fixture.level, actor.stand());
		helper.assertTrue(action.pulses == 0, "The Stand banked action progress while stopped");
		travelTick(fixture.level, actor.stand());
		helper.assertTrue(action.pulses == 1 && actor.stand().tickCount == age + 2,
				"The Stand lost the partial action step it had before stopped time");
		assertTravel(helper, actor.stand(), stoppedAt, TRAVEL.scale(2 * AREA_RATE), "Resumed Stand");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void slowedStandKeepsItsOwnerAnchorInIdleAndManualControl(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summonForMob(fixture.origin);
		fixture.level.tickNonPassenger(actor.stand());
		helper.assertTrue(actor.stand().isFollowingUser(), "Fixture: the idle Stand was not following");
		Vec3 before = actor.stand().position();
		Vec3 ownerStep = new Vec3(1.25D, 0.0D, 0.0D);
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_idle"), fixture.area(), AREA_RATE,
				entity -> entity == actor.user()));
		actor.user().setPos(actor.user().position().add(ownerStep));
		fixture.level.tickNonPassenger(actor.stand());
		assertTravel(helper, actor.stand(), before, ownerStep, "Idle Stand following a translated owner");

		StandEntity stand = actor.stand();
		stand.setManuallyControlled(true);
		helper.assertTrue(stand.isManuallyControlled() && stand.isControlledByLocalInstance(),
				"Fixture: the mob's Stand did not enter manual control on the server");
		Vec3 manualStart = stand.position();
		actor.user().setPos(actor.user().position().add(ownerStep));
		stand.manualControlInput(TRAVEL);
		fixture.level.tickNonPassenger(stand);
		assertTravel(helper, stand, manualStart, ownerStep.add(TRAVEL.scale(StandEntity.MANUAL_STEP_FACTOR * AREA_RATE)),
				"Manually controlled Stand following a translated owner");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stand_owner_time_flow_orphan")
	public static void standOutlivingItsOwnerUsesItsOwnScopedEntityTickRate(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summonForMob(fixture.origin);
		park(actor);
		StandEntity stand = actor.stand();
		// Like a decoy's Stand, this Stand can outlive its owner while still holding the old reference.
		stand.healthLinkedWithUser = false;
		actor.user().discard();
		helper.assertTrue(stand.isAlive() && stand.getUser() == actor.user() && actor.user().isRemoved()
				&& fixture.level.isPositionEntityTicking(stand.blockPosition()),
				"Fixture: expected an entity-ticking Stand whose user reference is stale");
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_orphan"), fixture.area(), AREA_RATE,
				entity -> entity == stand));
		helper.assertTrue(TimeFlowFields.entityRate(stand) == AREA_RATE,
				"The surviving Stand must fall back to its own field eligibility");
		helper.assertTrue(TimeFlowEntitySync.rateFor(stand) == AREA_RATE,
				"The clients of a Stand that outlived its owner are not told the rate the level ticks it at");
		int age = stand.tickCount;
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(stand.isAlive() && stand.tickCount - age == 2,
					"The unowned Stand should tick twice in eight server ticks in its own area, got " + (stand.tickCount - age));
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "stand_owner_time_flow_projectile")
	public static void standProjectileUsesTheCastersClockAndOrdinaryShotUsesItsOwnField(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor caster = fixture.summon(fixture.origin);
		Vec3 launch = fixture.origin.add(0, 0, -3);
		Snowball standShot = fixture.launchSnowball(caster.stand(), launch);
		Snowball ordinaryShot = fixture.launchSnowball(caster.user(), launch);
		Set<UUID> affectedIds = Set.of(standShot.getUUID(), ordinaryShot.getUUID());
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_projectile"), fixture.area(), AREA_RATE,
				entity -> affectedIds.contains(entity.getUUID())));
		helper.assertTrue(standShot.chunkPosition().equals(fixture.chunk) && ordinaryShot.chunkPosition().equals(fixture.chunk)
				&& caster.user().chunkPosition().equals(fixture.chunk) && Float.isNaN(TimeFlowFields.entityRate(caster.user())),
				"Fixture: both shots must start in the field with an exempt caster");
		helper.assertTrue(TimeFlowEntitySync.rateFor(standShot) == 1.0F && TimeFlowEntitySync.rateFor(ordinaryShot) == AREA_RATE,
				"The clients of a Stand's shot and of an ordinary one are not told the rates the level ticks them at");
		int standShotAge = standShot.tickCount;
		int ordinaryShotAge = ordinaryShot.tickCount;
		helper.runAfterDelay(8, () -> {
			int standTicks = standShot.tickCount - standShotAge;
			int ordinaryTicks = ordinaryShot.tickCount - ordinaryShotAge;
			helper.assertTrue(!standShot.isRemoved() && !ordinaryShot.isRemoved() && standTicks == 8 && ordinaryTicks == 2,
					"Expected 8 exempt Stand-shot ticks and 2 spatially slowed ordinary-shot ticks, got "
							+ standTicks + " and " + ordinaryTicks);
			assertTravel(helper, standShot, launch, snowballTravel(8), "Exempt Stand shot");
			assertTravel(helper, ordinaryShot, launch, snowballTravel(2), "Ordinary shot in the field");

			CompoundTag saved = standShot.saveWithoutId(new CompoundTag());
			caster.power().getPowerType().forceUnsummon(caster.user(), caster.power());
			Snowball restored = EntityType.SNOWBALL.create(fixture.level);
			helper.assertTrue(restored != null, "Fixture: could not create a snowball for loading");
			restored.load(saved);
			helper.assertTrue(restored.getOwner() == null && EntityTimeRates.timeSubject(restored) == caster.user()
					&& Float.isNaN(TimeFlowFields.entityRate(restored)),
					"The saved Stand shot lost its caster's exemption when its original Stand was gone");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = "stand_owner_time_flow_part")
	public static void partsAreToldTheRateTheirClientsTickThemAt(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summon(fixture.origin);
		park(actor);
		// A barrier counts plain ticks, which the level holds to its user's clock. A punch keeps its owner's time in a
		// step of its own each tick, however many ticks the level gives it.
		HGBarrierEntity barrier = new HGBarrierEntity(actor.stand(), fixture.level);
		BlockPos held = BlockPos.containing(fixture.origin.add(0, 0, -5));
		barrier.setOriginBlockPos(held);
		barrier.attachToBlockPos(held);
		fixture.entities.add(barrier);
		helper.assertTrue(fixture.level.addFreshEntity(barrier), "Fixture: could not add the barrier");
		HamonZoomPunchEntity punch = new HamonZoomPunchEntity(actor.user(), fixture.level);
		punch.setPos(fixture.origin.add(0, 0, 5));
		fixture.add(new Field(JojoMod.resLoc("test_stand_owner_part"), fixture.area(), AREA_RATE,
				entity -> entity == actor.user() || entity == punch));
		helper.assertTrue(TimeFlowFields.entityRate(actor.user()) == AREA_RATE && !barrier.usesOwnerTimeSteps()
				&& punch.usesOwnerTimeSteps() && punch.chunkPosition().equals(fixture.chunk)
				&& LevelTickRateState.scheduledRate(punch) == AREA_RATE,
				"Fixture: a slowed user's barrier, and a punch the level ticks at the rate of the field it is in");
		float told = TimeFlowEntitySync.rateFor(barrier);
		helper.assertTrue(told == AREA_RATE,
				"A part that counts plain ticks is told to its clients at " + told + ", not at its user's rate");
		helper.assertTrue(TimeFlowEntitySync.rateFor(punch) == 1.0F,
				"A part that keeps its owner's time was told to its clients at a rate: they tick it once a tick");
		int age = barrier.tickCount;
		long from = fixture.level.getGameTime();
		helper.runAfterDelay(8, () -> {
			// A client steps the barrier as the level does: the same count through the same step indices.
			int onClient = 0;
			for (long index = from + 1; index <= fixture.level.getGameTime(); index++) {
				onClient += TimeFlowEntityClock.stepsAt(index, told);
			}
			int onServer = barrier.tickCount - age;
			helper.assertTrue(!barrier.isRemoved() && onServer == 2 && onClient == onServer,
					"In eight server ticks the barrier aged " + onServer + " and a client told its rate " + onClient
							+ ", not 2 each");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aMobStandsFingerReadsItsSyncedActionRate(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summonForMob(fixture.origin);
		park(actor);
		fixture.add(new Field(JojoMod.resLoc("test_mob_stand_part_rate"), fixture.area(), AREA_RATE,
				entity -> entity == actor.user()));
		fixture.level.tickNonPassenger(actor.stand());

		FingerProbe serverFinger = new FingerProbe(actor.stand(), fixture.level);
		fixture.entities.add(serverFinger);
		serverFinger.setPos(actor.stand().position());
		fixture.level.tickNonPassenger(serverFinger);
		float serverStep = serverFinger.lastStep();
		helper.assertTrue(serverStep == AREA_RATE, "Fixture: the server finger did not advance at " + AREA_RATE);

		TrackedClientLevel client = new TrackedClientLevel(fixture.level);
		Zombie clientUser = new Zombie(EntityType.ZOMBIE, client);
		client.track(clientUser, actor.user());
		StandEntity clientStand = new TrackedStand(fixture.level, client);
		client.track(clientStand, actor.stand());
		var tracked = actor.stand().getEntityData().getNonDefaultValues();
		helper.assertTrue(tracked != null, "Fixture: no tracked data was emitted for the server Stand");
		RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), fixture.level.registryAccess());
		try {
			ClientboundSetEntityDataPacket.STREAM_CODEC.encode(wire, new ClientboundSetEntityDataPacket(actor.stand().getId(), tracked));
			ClientboundSetEntityDataPacket received = ClientboundSetEntityDataPacket.STREAM_CODEC.decode(wire);
			client.getEntity(received.id()).getEntityData().assignValues(received.packedItems());
		}
		finally {
			wire.release();
		}
		helper.assertTrue(clientStand.getUser() == clientUser && clientStand.ownerTimeActionRate() == serverStep
				&& EntityTimeRates.standRate(EntityTimeRates.Channel.STAND_ACTIONS, clientUser) == 1.0F,
				"Fixture: the replicated mob Stand must know the server rate through its tracked data");
		FingerProbe clientFinger = new FingerProbe(clientStand, client);
		clientFinger.setPos(clientStand.position());
		clientFinger.tick();
		float clientStep = clientFinger.lastStep();
		helper.assertTrue(clientStep == serverStep,
				"A mob Stand's finger used client rate " + clientStep + " but advanced at " + serverStep + " on the server");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aStandPartKeepsItsDirectTickRateAndAdvancesOwnerTimeOnce(GameTestHelper helper) {
		if (PART_TICKS_REGISTERED.compareAndSet(false, true)) {
			EntityTimeRates.register(PART_TICK_PROVIDER, (entity, channel) -> channel == EntityTimeRates.Channel.ENTITY_TICK
					&& entity instanceof FingerProbe && entity.getTags().contains(PART_TICK_TAG) ? 3.0F : EntityTimeRates.NO_RATE);
		}
		Fixture fixture = new Fixture(helper);
		Actor actor = fixture.summonForMob(fixture.origin);
		park(actor);
		fixture.add(new Field(JojoMod.resLoc("test_stand_part_whole_ticks"), fixture.area(), 3.0F, entity -> entity == actor.user()));
		FingerProbe finger = new FingerProbe(actor.stand(), fixture.level);
		fixture.entities.add(finger);
		finger.setPos(actor.stand().position());
		finger.addTag(PART_TICK_TAG);
		helper.assertTrue(fixture.level.addFreshEntity(finger) && EntityTimeRates.timeSubject(finger) == actor.user(),
				"Fixture: the finger did not link to the Stand's mob user");

		fixture.level.tickNonPassenger(finger);
		helper.assertTrue(finger.tickCount == 3,
				"An explicitly paced owner-time part must get three server ticks, got " + finger.tickCount);
		helper.assertTrue(finger.lastStep() == 1.0F && finger.ageInOwnerTime() == 3.0D,
				"Three server ticks must advance the part by three owner ticks, got " + finger.ageInOwnerTime());
		helper.assertTrue(EntityTimeRates.governs(EntityTimeRates.Channel.ENTITY_TICK, finger, PART_TICK_PROVIDER)
				&& EntityTimeRates.rateExcluding(EntityTimeRates.Channel.ENTITY_TICK, finger, PART_TICK_PROVIDER) == 1.0F
				&& TimeFlowEntitySync.rateFor(finger) == 1.0F,
				"The direct part provider must govern the server schedule without pacing the client frame");
		helper.succeed();
	}

	private static final class FingerProbe extends SPStarFingerEntity {
		private FingerProbe(StandEntity stand, Level level) {
			super(stand, level);
		}

		private float lastStep() {
			return ownerTimeStep();
		}

		private double ageInOwnerTime() {
			return ownerTicks();
		}
	}

	/** Build the headless Stand before binding it to the logical client that receives its data. */
	private static final class TrackedStand extends StandEntity {
		private TrackedStand(ServerLevel server, TrackedClientLevel client) {
			super(ModEntityTypes.HUMANOID_STAND.get(), server);
			setLevel(client);
		}

		@Override
		public boolean isPickable() {
			// Client picking normally consults the viewer's camera, which this packet receiver does not have.
			return false;
		}
	}

	/** Models client-side entity lookup and tracked data on a dedicated server, without a renderer or client world. */
	private static final class TrackedClientLevel extends Level {
		private final ServerLevel source;
		private final EntityLookup<Entity> visible = new EntityLookup<>();
		private final EntitySectionStorage<Entity> sections = new EntitySectionStorage<>(Entity.class, key -> Visibility.TRACKED);
		private final LevelEntityGetter<Entity> tracked = new LevelEntityGetterAdapter<>(visible, sections);

		private TrackedClientLevel(ServerLevel source) {
			super((WritableLevelData) source.getLevelData(), source.dimension(), source.registryAccess(),
					source.dimensionTypeRegistration(), source::getProfiler, true, false, 0L, 0);
			this.source = source;
		}

		private void track(Entity copy, Entity original) {
			copy.setId(original.getId());
			copy.setUUID(original.getUUID());
			copy.setPos(original.position());
			visible.add(copy);
			sections.getOrCreateSection(SectionPos.asLong(copy.blockPosition())).add(copy);
		}

		@Override public Entity getEntity(int id) { return tracked.get(id); }
		@Override public List<? extends Player> players() { return List.of(); }
		@Override public ChunkSource getChunkSource() { return source.getChunkSource(); }
		@Override protected LevelEntityGetter<Entity> getEntities() { return tracked; }
		@Override public LevelTickAccess<Block> getBlockTicks() { throw new UnsupportedOperationException(); }
		@Override public LevelTickAccess<Fluid> getFluidTicks() { throw new UnsupportedOperationException(); }
		@Override public TickRateManager tickRateManager() { return source.tickRateManager(); }
		@Override public FeatureFlagSet enabledFeatures() { return source.enabledFeatures(); }
		@Override public RecipeManager getRecipeManager() { return source.getRecipeManager(); }
		@Override public PotionBrewing potionBrewing() { return source.potionBrewing(); }
		@Override public Scoreboard getScoreboard() { return source.getScoreboard(); }
		@Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return source.getUncachedNoiseBiome(x, y, z); }
		@Override public float getShade(Direction direction, boolean shade) { return 1.0F; }
		@Override public String gatherChunkSourceStats() { return "tracked entities only"; }
		@Override public MapItemSavedData getMapData(MapId id) { throw new UnsupportedOperationException(); }
		@Override public void setMapData(MapId id, MapItemSavedData data) { throw new UnsupportedOperationException(); }
		@Override public MapId getFreeMapId() { throw new UnsupportedOperationException(); }
		@Override public void setDayTimeFraction(float fraction) { throw new UnsupportedOperationException(); }
		@Override public float getDayTimeFraction() { return 0.0F; }
		@Override public void setDayTimePerTick(float rate) { throw new UnsupportedOperationException(); }
		@Override public float getDayTimePerTick() { return 1.0F; }
		@Override public void sendBlockUpdated(BlockPos pos, BlockState before, BlockState after, int flags) {}
		@Override public void destroyBlockProgress(int breaker, BlockPos pos, int progress) {}
		@Override public void levelEvent(Player player, int type, BlockPos pos, int data) {}
		@Override public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
		@Override public void playSeededSound(Player player, double x, double y, double z, Holder<SoundEvent> sound,
				SoundSource category, float volume, float pitch, long seed) {}
		@Override public void playSeededSound(Player player, Entity entity, Holder<SoundEvent> sound,
				SoundSource category, float volume, float pitch, long seed) {}
	}

	private static Vec3 snowballTravel(int ticks) {
		double drag = 0.99F;
		return TRAVEL.scale((1.0D - Math.pow(drag, ticks)) / (1.0D - drag));
	}

	private static StandEntityBarrage startBarrage(GameTestHelper helper, Actor actor) {
		park(actor);
		StandEntity stand = actor.stand();
		LivingEntity user = actor.user();
		StandPower power = actor.power();
		power.setResolveLevel(2);
		power.setStamina(power.getMaxStamina());
		user.getAttribute(ModEntityAttributes.STAND_SPEED).setBaseValue(5.0D);
		StandEntity.updateStandStatAttributes(stand, user);
		stand.updateStrengthMultipliers();
		// Exactly one swing per action tick; the remainder path otherwise has random delay.
		helper.assertTrue(StandStatFormulas.getBarrageHitsPerSecond(stand.getAttackSpeed()) == 20,
				"Fixture: the barrage does not have one swing per action tick");
		user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
		user.setXRot(-90.0F);
		user.xRotO = -90.0F;
		stand.setXRot(-90.0F);
		stand.xRotO = -90.0F;
		Ability base = power.getAbility("barrage");
		helper.assertTrue(base != null, "Fixture: missing registered Star Platinum barrage");
		var selection = power.updateAvailableMoves().getContextVariationContainer(base);
		helper.assertTrue(AbilityInput.withConditionCheck(selection, user, InputMethod.HOLD),
				"Fixture: the registered barrage HOLD was refused");
		BufferingState buffering = BufferingState.clickOnly();
		var held = AbilityInput.keyPress((short) 117, selection.ability, user, null, InputMethod.HOLD, 0, buffering, base.getAbilityId());
		helper.assertTrue(buffering.isActionSuccess && held != null && held.action instanceof StandEntityBarrage barrage
				&& barrage == stand.getCurStandAction() && barrage.getPhase() == ActionPhase.PERFORM,
				"Fixture: the registered barrage did not enter PERFORM");
		return (StandEntityBarrage) held.action;
	}

	private static int tickBarrage(ServerLevel level, StandEntity stand, StandEntityBarrage barrage) {
		float before = barrage.getPhaseTick();
		level.tickNonPassenger(stand);
		// The action keeps its last hit value while the fractional clock waits.
		return barrage.getPhaseTick() > before ? barrage.hitsThisTick : 0;
	}

	private static void park(Actor actor) {
		StandEntity stand = actor.stand();
		stand.setCanFollowUser(false);
		stand.setPos(actor.user().position().add(0, 0, 1));
		stand.setDeltaMovement(Vec3.ZERO);
	}

	private static void travelTick(ServerLevel level, StandEntity stand) {
		stand.setDeltaMovement(TRAVEL);
		level.tickNonPassenger(stand);
	}

	private static void assertTravel(GameTestHelper helper, Entity entity, Vec3 start, Vec3 expected, String subject) {
		Vec3 actual = entity.position().subtract(start);
		helper.assertTrue(actual.distanceTo(expected) < 1.0E-6D, subject + " displacement: expected " + expected + ", got " + actual);
	}

	private static PulseAction pulseAction(GameTestHelper helper, Actor actor) {
		StandEntityAbility ability = new StandEntityAbility(ModStandAbilities.PUNCH.get(),
				new AbilityId(PowerClass.STAND, actor.power().getPowerType().getId(), "gametest_owner_time_pulses"), PulseAction::new);
		ability.setDefaultPhaseLength(ActionPhase.PERFORM, 200);
		PulseAction action = (PulseAction) ability.initActionOnAbilityUse(helper.getLevel(), actor.user(), actor.stand(), null);
		LivingComponentAction.getComponent(actor.stand()).setAction(action, actor.user(), SyncType.NO_SYNC);
		helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && actor.stand().getCurStandAction() == action,
				"Fixture: the action probe did not enter the Stand's PERFORM phase");
		return action;
	}

	private static final class PulseAction extends EntityActionInstance {
		private int pulses;

		private PulseAction(EntityActionType ability) {
			super(ability);
		}

		@Override
		public void actionTick() {
			pulses++;
		}
	}

	private record Actor(LivingEntity user, StandPower power, StandEntity stand) {}

	private static final class Fixture implements GameTestListener {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final ChunkPos chunk;
		private final Vec3 origin;
		private final List<Entity> entities = new ArrayList<>();
		private final List<StandPower> powers = new ArrayList<>();
		private UUID fieldId;
		private ServerPlayer trigger;

		private Fixture(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			BlockPos template = helper.absolutePos(BlockPos.ZERO);
			chunk = new ChunkPos(template);
			origin = new Vec3(chunk.getMiddleBlockX() + 0.5D, template.getY() + 20.0D, chunk.getMiddleBlockZ() + 0.5D);
			helper.testInfo.addListener(this);
		}

		private Scope area() {
			return Scope.area(level.dimension(), chunk, 0);
		}

		private void add(Field field) {
			fieldId = TimeFlowFields.add(level.getServer(), field);
		}

		private StandType starPlatinum() {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null, "Fixture: missing registered Star Platinum");
			return type;
		}

		private Actor summon(Vec3 position) {
			return summon(GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL), position);
		}

		private Actor summonForMob(Vec3 position) {
			var user = EntityType.ZOMBIE.create(level);
			helper.assertTrue(user != null, "Fixture: could not create the Stand user");
			user.setNoAi(true);
			return summon(user, position);
		}

		private Actor summon(LivingEntity user, Vec3 position) {
			entities.add(user);
			user.setNoGravity(true);
			user.moveTo(position.x, position.y, position.z, 0.0F, 0.0F);
			helper.assertTrue(level.addFreshEntity(user), "Fixture: could not add the Stand user");
			StandPower power = PowerClass.STAND.attachGet(user);
			powers.add(power);
			StandType type = starPlatinum();
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Fixture: could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user && stand.isAddedToLevel(),
					"Fixture: the summoned Stand was not linked to its user in the level");
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			return new Actor(user, power, stand);
		}

		private ServerPlayer thoughtTrigger() {
			GameProfile profile = new GameProfile(UUID.randomUUID(), "ThoughtStandTest");
			trigger = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			trigger.setPos(origin.x, origin.y, origin.z);
			// The trigger is sampled by UUID on ServerTick.Post without putting a player in the level.
			testPlayers().put(trigger.getUUID(), trigger);
			return trigger;
		}

		private Snowball launchSnowball(LivingEntity source, Vec3 position) {
			Snowball snowball = new Snowball(level, source);
			entities.add(snowball);
			snowball.setPos(position);
			snowball.setNoGravity(true);
			snowball.setDeltaMovement(TRAVEL);
			helper.assertTrue(level.addFreshEntity(snowball) && snowball.getOwner() == source,
					"Fixture: could not spawn the snowball with its shooter");
			return snowball;
		}

		@SuppressWarnings("unchecked")
		private Map<UUID, ServerPlayer> testPlayers() {
			try {
				var field = PlayerList.class.getDeclaredField("playersByUUID");
				field.setAccessible(true);
				return (Map<UUID, ServerPlayer>) field.get(level.getServer().getPlayerList());
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not install a simulated online thought trigger", error);
			}
		}

		private void close() {
			if (fieldId != null) {
				TimeFlowFields.remove(level.getServer(), fieldId);
			}
			if (trigger != null) {
				testPlayers().remove(trigger.getUUID(), trigger);
			}
			for (StandPower power : powers) {
				if (power.isSummoned()) {
					power.getPowerType().forceUnsummon(power.getUser(), power);
				}
			}
			entities.forEach(Entity::discard);
		}

		@Override public void testStructureLoaded(GameTestInfo info) {}
		@Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
		@Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
	}
}
