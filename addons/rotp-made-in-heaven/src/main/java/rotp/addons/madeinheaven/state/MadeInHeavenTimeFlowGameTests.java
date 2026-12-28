package rotp.addons.madeinheaven.state;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.network.CriticalPointPayload;
import rotp.addons.madeinheaven.network.CriticalPointPayload.Phase;
import rotp.addons.madeinheaven.network.TimeAccelerationStatePayload;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.EntityTimeRates.Channel;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.UniverseResetExemptionEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.movement_input_sync.ClPlayerMovementInputPacket;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class MadeInHeavenTimeFlowGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final String SHARED = "rotp_mih.gametest.flow_shared";
    private static final String EXEMPT = "rotp_mih.gametest.flow_exempt";
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final TicketType<Long> CRITICAL_TEST_TICKET =
            TicketType.create("rotp_mih_critical_test", Comparator.<Long>naturalOrder());

    private MadeInHeavenTimeFlowGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihMergedClimbThought", timeoutTicks = 85)
    public static void mihMergedClimbUsesCoreThoughtAndCleansUp(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        registerImmunities();
        ServerPlayer owner = scene.madeInHeaven("flow-thought");
        ServerPlayer shared = scene.player("flow-shared", new Vec3(5.5, 2.0, 2.5), true);
        shared.addTag(SHARED);
        Cow target = scope.cow(new Vec3(4.5, 2.0, 5.5));
        Cow exempt = scope.cow(new Vec3(6.5, 2.0, 5.5));
        exempt.addTag(EXEMPT);
        Cow outside = Objects.requireNonNull(EntityType.COW.create(scene.server.getLevel(Level.NETHER)));
        scope.cleanup.add(outside::discard);
        TimeAccelerationState state = startNormalClimb(scope, owner);

        helper.assertTrue(state.isMergedClimb() && state.mode() == TimeAccelerationMode.WORLD_ACCELERATES
                        && EntityTimeRates.fieldRate(Channel.MOTION, owner) == 2.0F
                        && EntityTimeRates.fieldRate(Channel.BEING, shared) == 2.0F
                        && chunkRate(owner) == 2.0F && Float.isNaN(TimeFlowFields.entityRate(outside))
                        && Float.isNaN(TimeFlowFields.entityRate(target)),
                "The climb did not start in the scoped world mode with the owner and shared player on core rates");
        owner.setSprinting(true);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
        owner.startUsingItem(InteractionHand.MAIN_HAND);
        owner.doTick();
        helper.assertTrue(owner.getTicksUsingItem() == 2 && !TimeLagService.isOwnerAdapted(owner),
                "The owner did not draw the bow at exactly the core's 2x rate");
        owner.stopUsingItem();
        owner.setSprinting(false);

        int total = 4650;
        helper.assertTrue(ClimbTimeFlow.progress(total - 1) < 1.0F && ClimbTimeFlow.progress(total) == 1.0F,
                "Climb progress did not include the top-phase hold");
        advanceTo(scene, state, 930);
        input(owner, 1.0F);
        helper.runAfterDelay(13, () -> {
            helper.assertTrue(Float.isNaN(TimeFlowFields.entityRate(target)),
                    "Stationary movement input turned on thought slowdown");
            input(owner, 0.0F);
            helper.runAfterDelay(9, () -> {
                helper.assertTrue(Float.isNaN(TimeFlowFields.entityRate(target)), "The owner had not been still for ten ticks");
                helper.runAfterDelay(1, () -> {
                    helper.assertTrue(TimeFlowFields.entityRate(target) == 0.5F
                                    && Float.isNaN(TimeFlowFields.entityRate(exempt))
                                    && TimeFlowFields.entityRate(owner) == state.multiplier()
                                    && TimeFlowFields.entityRate(shared) == state.multiplier(),
                            "Ten still samples did not select the first stage or respect the owner and exemptions");
                    verifyLaterStages(helper, scene, state, target);
                    int targetAge = target.tickCount;
                    helper.runAfterDelay(40, () -> {
                        helper.assertTrue(target.tickCount == targetAge + 1,
                                "The final 1/40 thought stage did not run a single native cow tick in forty");
                        move(owner);
                        helper.runAfterDelay(1, () -> {
                            helper.assertTrue(TimeFlowFields.entityRate(target) == 0.025F,
                                    "Thought ended after one qualifying motion sample");
                            move(owner);
                            helper.runAfterDelay(1, () -> {
                                helper.assertTrue(Float.isNaN(TimeFlowFields.entityRate(target)),
                                        "Two qualifying motion samples did not restore the world mode");
                                helper.assertTrue(TimeAccelerationService.togglePause(owner)
                                                && Float.isNaN(TimeFlowFields.entityRate(owner)) && chunkRate(owner) == 1.0F,
                                        "Pausing left the merged field active");
                                helper.assertTrue(TimeAccelerationService.togglePause(owner)
                                                && TimeFlowFields.entityRate(owner) == state.multiplier(),
                                        "Resuming failed to restore the base field");
                                scene.offline(owner);
                                TimeAccelerationService.tick(scene.server);
                                helper.assertTrue(!state.hasSession() && !TimeFlowFields.hasFields(scene.server),
                                        "The field outlived its missing owner");
                                helper.succeed();
                            });
                        });
                    });
                });
            });
        });
    }

    private static void verifyLaterStages(GameTestHelper helper, Scene scene, TimeAccelerationState state, Cow target) {
        int[] thresholds = {1860, 2790, 3720, 4418};
        float[] rates = {0.5F, 0.25F, 0.125F, 0.0625F, 0.025F};
        for (int index = 0; index < thresholds.length; index++) {
            advanceTo(scene, state, thresholds[index] - 1);
            helper.assertTrue(TimeFlowFields.entityRate(target) == rates[index],
                    "Thought stepped up before the boundary at " + thresholds[index]);
            advanceTo(scene, state, thresholds[index]);
            helper.assertTrue(TimeFlowFields.entityRate(target) == rates[index + 1],
                    "Wrong thought rate at the boundary at " + thresholds[index]);
        }
        var source = TimeAccelerationStatePayload.from(state);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.server.registryAccess());
        try {
            TimeAccelerationStatePayload.STREAM_CODEC.encode(buffer, source);
            helper.assertTrue(source.equals(TimeAccelerationStatePayload.STREAM_CODEC.decode(buffer))
                            && source.climb().thinkingActive() && source.climb().thoughtRate() == 0.025F,
                    "The climb snapshot lost the server's thought rate or session");
        }
        finally {
            buffer.release();
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihMergedClimbVehicles", timeoutTicks = 40)
    public static void mihMergedClimbAcceleratesVehicleMotionOnce(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        ServerPlayer owner = scene.madeInHeaven("flow-vehicles");
        Cow target = scope.cow(new Vec3(4.5, 2.0, 3.5));
        TimeAccelerationState state = startNormalClimb(scope, owner);
        advanceTo(scene, state, 1505);
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(state.multiplier() == 4 && TimeFlowFields.entityRate(target) == 0.5F,
                    "Setup: expected 4x world acceleration while the owner is thinking");
            Vec3 start = helper.absoluteVec(new Vec3(1.5, 17.0, 1.5));
            Boat boat = scope.spawn(EntityType.BOAT, start);
            Minecart cart = scope.spawn(EntityType.MINECART, start.add(0, 4, 0));
            checkEmptyVehicle(helper, scene.level, boat);
            checkEmptyVehicle(helper, scene.level, cart);
            checkOccupiedBoat(scope);
            helper.succeed();
        });
    }

    private static void checkEmptyVehicle(GameTestHelper helper, ServerLevel level, Entity vehicle) {
        Vec3 start = vehicle.position();
        vehicle.setNoGravity(true);
        vehicle.setDeltaMovement(0.3, 0.0, 0.0);
        int age = vehicle.tickCount;
        level.tickNonPassenger(vehicle);
        double moved = vehicle.getX() - start.x;
        helper.assertTrue(EntityTimeRates.fieldRate(Channel.ENTITY_TICK, vehicle) == 4.0F
                        && moved > 0.7 && moved <= 1.21 && vehicle.tickCount == age + 1,
                "The empty vehicle did not advance only its motion with the 4x base field: " + vehicle + " moved " + moved);
    }

    private static void checkOccupiedBoat(TestScope scope) {
        Scene scene = scope.scene;
        BlockPos water = scene.helper.absolutePos(new BlockPos(4, 12, 4));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 2; z++) {
                BlockPos pos = water.offset(x, 0, z);
                scope.set(scene.level, pos.below(), Blocks.STONE.defaultBlockState());
                scope.set(scene.level, pos, Blocks.WATER.defaultBlockState());
            }
        }
        Vec3 start = Vec3.atBottomCenterOf(water).add(0, 0.75, 0);
        Boat boat = scope.spawn(EntityType.BOAT, start);
        ServerPlayer rider = scene.player("flow-rider", new Vec3(4.5, 12.75, 4.5), true);
        scene.helper.assertTrue(rider.startRiding(boat, true), "Setup: rider could not board the boat");
        rider.connection.handlePlayerInput(new ServerboundPlayerInputPacket(1.0F, 1.0F, false, false));
        int riderAge = rider.tickCount;
        int boatAge = boat.tickCount;
        scene.level.tickNonPassenger(boat);
        double moved = boat.getZ() - start.z;
        scene.helper.assertTrue(moved > 0.3 && moved < 0.5 && boat.getYRot() < -5.0F
                        && boat.tickCount == boatAge + 1 && rider.tickCount == riderAge + 1,
                "The occupied boat did not take four rowing steps with one boat and one rider tick: " + moved);
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihCriticalCrossing", timeoutTicks = 220)
    public static void mihCriticalCrossingBreathesAndArrivesOnSchedule(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        registerImmunities();
        UniverseGate.forceMultiplayerForTests(false);
        var spawnRadius = scene.level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS);
        int previousRadius = spawnRadius.get();
        spawnRadius.set(0, scene.server);
        scope.cleanup.add(() -> spawnRadius.set(previousRadius, scene.server));
        ServerPlayer owner = scene.madeInHeaven("flow-cosmic");
        ServerPlayer anchor = scene.player("flow-anchor", new Vec3(4.5, 3.0, 3.5), true);
        ServerPlayer fallback = scene.player("flow-fallback", new Vec3(6.5, 3.0, 3.5), true);
        ServerPlayer offline = scene.player("flow-offline", new Vec3(7.5, 3.0, 4.5), true);
        ServerPlayer spared = scene.player("flow-spared", new Vec3(5.5, 3.0, 6.5), true);
        spared.addTag(EXEMPT);
        Vec3 sparedPlace = spared.position();
        owner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        owner.setAirSupply(100);
        anchor.setAirSupply(300);
        prepareRespawns(scope, owner, anchor, fallback);
        for (ServerPlayer player : List.of(offline, spared)) {
            player.setRespawnPosition(owner.getRespawnDimension(), owner.getRespawnPosition(), 0.0F, false, false);
        }
        DimensionTransition ownerTarget = target(owner);
        DimensionTransition anchorTarget = target(anchor);
        helper.assertTrue(!ownerTarget.missingRespawnBlock() && anchorTarget.newLevel().dimension() == Level.NETHER
                        && !anchorTarget.missingRespawnBlock() && target(fallback).missingRespawnBlock(),
                "Setup: the bed, Nether anchor and invalid personal spawn must resolve through vanilla");
        Boat boat = scope.spawn(EntityType.BOAT, owner.position());
        boat.setNoGravity(true);
        helper.assertTrue(owner.startRiding(boat, true), "Setup: owner could not board before the crossing");
        BlockPos cell = helper.absolutePos(BlockPos.ZERO);
        ChunkPos cowChunk = new ChunkPos(cell);
        var chunks = scene.level.getChunkSource();
        long ticket = cowChunk.toLong();
        chunks.addRegionTicket(CRITICAL_TEST_TICKET, cowChunk, 2, ticket);
        scope.cleanup.add(() -> chunks.removeRegionTicket(CRITICAL_TEST_TICKET, cowChunk, 2, ticket));
        Cow cow = scope.spawn(EntityType.COW,
                new Vec3(cowChunk.getMinBlockX() + 8.5, cell.getY() + 16.0, cowChunk.getMinBlockZ() + 8.5));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        helper.assertTrue(scene.level.isPositionEntityTicking(cow.blockPosition()),
                "Setup: the cow was outside an entity-ticking chunk");
        int cowAge = cow.tickCount;
        Vec3 cowStart = cow.position();
        AtomicInteger exemptions = new AtomicInteger();
        scope.listen(LivingBreatheEvent.class, event -> {
            if (event.getEntity() == owner) {
                event.setCanBreathe(true);
                event.setRefillAirAmount(10);
            }
        });
        scope.listen(UniverseResetExemptionEvent.class, event -> exemptions.incrementAndGet());

        TimeAccelerationState climb = new TimeAccelerationState();
        climb.beginMergedClimb(owner.getUUID());
        int start = scene.server.getTickCount();
        UniverseResetService.onClimbEnd(owner, climb);
        CriticalPointPayload cosmic = latest(scene, owner);
        helper.assertTrue(cosmic.phase() == Phase.COSMIC && cosmic.elapsedTicks() == 0 && cosmic.durationTicks() == 150
                        && cosmic.phaseStartTick() == start && climb.occurrenceId().equals(cosmic.session())
                        && cosmic.equals(latest(scene, anchor)) && scene.data.blocksClimb() && scene.data.resetCount() == 0
                        && exemptions.get() == 1,
                "All online players did not enter a fresh 150-tick cosmic phase");
        // The mock connection does not drive doTick. Give the owner the vanilla path and leave the others to the fallback.
        helper.onEachTick(() -> {
            if (scene.data.criticalInProgress()) {
                owner.doTick();
                helper.assertTrue(scene.level.isPositionEntityTicking(cow.blockPosition()) && !MobAiPause.isPaused(cow),
                        "The crossing changed the cow's chunk or froze its AI");
            }
        });
        helper.runAfterDelay(1, () -> scene.offline(offline));
        helper.runAfterDelay(149, () -> {
            helper.assertTrue(latest(scene, anchor).phase() == Phase.COSMIC && anchor.serverLevel() == scene.level
                            && anchor.getAirSupply() == 300 && owner.getAirSupply() == 100 && scene.data.resetCount() == 0,
                    "Cosmic ended early or changed a player's air");
            helper.assertTrue(cow.tickCount - cowAge == 149,
                    "Cosmic changed the cow's natural tick count: " + (cow.tickCount - cowAge));
        });
        helper.runAfterDelay(151, () -> {
            CriticalPointPayload white = latest(scene, anchor);
            helper.assertTrue(white.phase() == Phase.WHITE && white.phaseStartTick() == start + 150
                            && white.elapsedTicks() == 0 && white.durationTicks() == 50
                            && owner.getAirSupply() == 100 && owner.getHealth() == owner.getMaxHealth(),
                    "White did not begin exactly 150 ticks later, or cosmic changed air or health");
            ServerPlayer late = scene.player("flow-late", new Vec3(2.5, 3.0, 6.5), true);
            UniverseResetService.onPlayerLogin(late);
            CriticalPointPayload joined = latest(scene, late);
            helper.assertTrue(joined.phase() == Phase.WHITE && joined.session().equals(cosmic.session())
                            && joined.phaseStartTick() == white.phaseStartTick() && joined.elapsedTicks() <= 1,
                    "A login during white did not receive the running phase and its elapsed time");
            assertCriticalCodec(helper, scene, joined);
        });
        helper.runAfterDelay(199, () -> {
            helper.assertTrue(anchor.serverLevel() == scene.level && owner.isPassenger()
                            && anchor.getAirSupply() == 300 && owner.getAirSupply() == 100 && scene.data.resetCount() == 0
                            && latest(scene, anchor).phase() == Phase.WHITE,
                    "White changed a player's air, arrived early or committed the reset count early");
        });
        helper.runAfterDelay(201, () -> {
            DimensionTransition world = target(fallback);
            helper.assertTrue(scene.data.resetCount() == 1 && scene.data.epoch() == 0 && !scene.data.cutDone()
                            && !scene.data.blocksClimb() && latest(scene, anchor).phase() == Phase.INACTIVE
                            && latest(scene, owner).phaseStartTick() == start + 200 && exemptions.get() == 1,
                    "The crossing did not finish once at tick 200, or incorrectly performed a legacy rewind");
            helper.assertTrue(at(owner, ownerTarget) && !owner.isPassenger(),
                    "The owner did not leave the boat at the personal bed: " + owner.position() + " / " + ownerTarget.pos());
            helper.assertTrue(owner.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET),
                    "The crossing moved the owner's equipped helmet");
            helper.assertTrue(at(anchor, anchorTarget),
                    "The player did not reach the personal Nether anchor: " + anchor.position() + " / " + anchorTarget.pos());
            helper.assertTrue(anchorTarget.newLevel().getBlockState(anchor.getRespawnPosition())
                            .getValue(RespawnAnchorBlock.CHARGE) == 2,
                    "The crossing used a charge from the Nether anchor");
            helper.assertTrue(at(fallback, world),
                    "An invalid personal spawn did not fall back to the Overworld spawn: " + fallback.position() + " / " + world.pos());
            helper.assertTrue(spared.serverLevel() == scene.level && spared.position().equals(sparedPlace)
                            && !scene.data.awaitsCriticalArrival(spared.getUUID()),
                    "The crossing moved one whom a rule leaves out: " + spared.position() + " / " + sparedPlace);
            helper.assertTrue(cow.isAlive() && cow.position().equals(cowStart) && cow.tickCount - cowAge == 201,
                    "White changed the cow's natural position or tick count: " + (cow.tickCount - cowAge));
            CompoundTag saved = scene.data.save(new CompoundTag(), scene.server.registryAccess());
            UniverseSavedData read = UniverseSavedData.load(saved, scene.server.registryAccess());
            helper.assertTrue(read.resetCount() == 1 && read.awaitsCriticalArrival(offline.getUUID()),
                    "The completed count or the offline pending arrival was not saved");
            scene.online(offline);
            UniverseResetService.onPlayerLogin(offline);
            helper.assertTrue(at(offline, target(offline)) && !scene.data.awaitsCriticalArrival(offline.getUUID()),
                    "The player who logged out before arrival was not moved exactly once on login");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihG4OfflineBeforeClimb", timeoutTicks = 220)
    public static void g4OfflineBeforeClimbArrivesAndClears(GameTestHelper helper) throws IOException {
        g4OfflineArrival(helper, Phase.INACTIVE);
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihG4OfflineCosmic", timeoutTicks = 220)
    public static void g4OfflineDuringCosmicArrivesAndClears(GameTestHelper helper) throws IOException {
        g4OfflineArrival(helper, Phase.COSMIC);
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihG4OfflineWhite", timeoutTicks = 220)
    public static void g4OfflineDuringWhiteArrivesAndClears(GameTestHelper helper) throws IOException {
        g4OfflineArrival(helper, Phase.WHITE);
    }

    private static void g4OfflineArrival(GameTestHelper helper, Phase departure) throws IOException {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        ServerPlayer owner = scene.madeInHeaven("g4-arrival-owner");
        ServerPlayer player = scene.player("g4-offline", new Vec3(4.5, 3.0, 3.5), true);
        BlockPos spawn = helper.absolutePos(new BlockPos(3, 8, 4));
        safeFloor(scope, scene.level, spawn);
        player.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
        DimensionTransition destination = target(player);
        player.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE));
        if (departure == Phase.INACTIVE) {
            Path file = MadeInHeavenUniverseGameTests.writeOfflineFixture(scene, player);
            scope.cleanup.add(() -> {
                try { Files.deleteIfExists(file); }
                catch (IOException error) { throw new UncheckedIOException(error); }
            });
            scene.offline(player);
            player.discard();
        }
        TimeAccelerationState climb = startNormalClimb(scope, owner);
        advanceToCrossing(scene, climb);
        if (departure != Phase.INACTIVE) {
            int delay = departure == Phase.COSMIC ? 25 : 165;
            helper.runAfterDelay(delay, () -> {
                helper.assertTrue(CriticalPointService.snapshot(scene.data).phase() == departure,
                        "Setup: departure must happen in " + departure);
                scene.offline(player);
                player.discard();
            });
        }
        helper.runAfterDelay(201, () -> {
            scene.restart();
            ServerPlayer back = scene.relogin(player);
            helper.assertTrue(at(back, destination), "G4-D2 " + departure + " login did not reach the personal spawn");
            helper.assertTrue(back.getInventory().isEmpty(), "G4-D2 " + departure + " login kept reset inventory");
            Vec3 later = helper.absoluteVec(new Vec3(6.5, 8.0, 6.5));
            back.setPos(later.x, later.y, later.z);
            back.getInventory().setItem(0, new ItemStack(Items.APPLE));
            ServerPlayer again = scene.relogin(back);
            helper.assertTrue(again.position().distanceToSqr(later) < 1.0E-4
                            && again.getInventory().getItem(0).is(Items.APPLE),
                    "G4-D2 " + departure + " login replayed arrival or inventory reset");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihG4Hazards", timeoutTicks = 285)
    public static void g4CrossingFreezesAirAndShieldsEnvironmentalDamage(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        ServerPlayer owner = scene.madeInHeaven("g4-hazard-owner");
        ServerPlayer target = scene.player("g4-hazard", new Vec3(4.5, 3.0, 3.5), true);
        AtomicBoolean breathable = new AtomicBoolean();
        scope.listen(LivingBreatheEvent.class, event -> {
            if (event.getEntity() == target) {
                event.setCanBreathe(breathable.get());
            }
        });
        // The mocked player first spends the ordinary join-invulnerability ticks in the world.
        helper.runAfterDelay(65, () -> {
            TimeAccelerationState climb = startNormalClimb(scope, owner);
            assertOrdinaryHazards(helper, target, "during the climb");
            advanceToCrossing(scene, climb);
            assertCrossingHazards(helper, target, breathable, Phase.COSMIC);
            helper.runAfterDelay(151, () -> {
                helper.assertTrue(CriticalPointService.snapshot(scene.data).phase() == Phase.WHITE,
                        "Setup: WHITE protection probe");
                assertCrossingHazards(helper, target, breathable, Phase.WHITE);
            });
            helper.runAfterDelay(201, () -> {
                assertOrdinaryHazards(helper, target, "after WHITE");
                helper.succeed();
            });
        });
    }

    private static void assertOrdinaryHazards(GameTestHelper helper, ServerPlayer target, String when) {
        target.setAirSupply(220);
        CommonHooks.onLivingBreathe(target, 1, 4);
        helper.assertTrue(target.getAirSupply() == 219, "MC-17 normal air consumption did not run " + when);
        target.invulnerableTime = 0;
        float health = target.getHealth();
        helper.assertTrue(target.hurt(target.damageSources().lava(), 1.0F) && target.getHealth() < health,
                "MC-17 normal lava damage did not run " + when);
        target.setHealth(target.getMaxHealth());
    }

    private static void assertCrossingHazards(GameTestHelper helper, ServerPlayer target, AtomicBoolean breathable,
            Phase phase) {
        target.setAirSupply(220);
        CommonHooks.onLivingBreathe(target, 1, 4);
        helper.assertTrue(target.getAirSupply() == 220, "MC-17 " + phase + " consumed air");
        breathable.set(true);
        CommonHooks.onLivingBreathe(target, 1, 4);
        helper.assertTrue(target.getAirSupply() == 220, "MC-17 " + phase + " refilled air");
        breathable.set(false);
        target.setAirSupply(-20);
        CommonHooks.onLivingBreathe(target, 1, 4);
        helper.assertTrue(target.getAirSupply() == -20, "MC-17 " + phase + " clamped depleted air");
        target.setAirSupply(220);

        var sources = target.damageSources();
        for (DamageSource source : List.of(sources.drown(), sources.inWall(), sources.fall(), sources.lava(),
                sources.inFire(), sources.onFire(), sources.campfire(), sources.hotFloor())) {
            target.invulnerableTime = 0;
            float health = target.getHealth();
            helper.assertTrue(!target.hurt(source, 1.0F) && target.getHealth() == health,
                    "MC-17 " + phase + " allowed environmental damage " + source.getMsgId());
        }
        target.invulnerableTime = 0;
        float health = target.getHealth();
        helper.assertTrue(target.hurt(sources.generic(), 1.0F) && target.getHealth() < health,
                "MC-17 " + phase + " blocked unrelated damage");
        target.setHealth(target.getMaxHealth());
    }

    private static void advanceToCrossing(Scene scene, TimeAccelerationState climb) {
        advanceTo(scene, climb, TimeAccelerationService.TOP_PHASE_START
                + MadeInHeavenServerConfig.universe().topPhaseHoldTicks());
        TimeAccelerationService.tick(scene.server);
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihTimeSystemMergedReset", timeoutTicks = 220)
    public static void timeSystemCompletesMergedReset(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        ServerPlayer owner = scene.madeInHeaven("flow-merge-owner");
        ServerPlayer affected = scene.player("flow-merge-other", new Vec3(4.5, 3, 3.5), true);
        affected.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE));
        owner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        BlockPos spawn = helper.absolutePos(new BlockPos(3, 8, 4));
        safeFloor(scope, scene.level, spawn);
        owner.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
        DimensionTransition destination = target(owner);

        TimeAccelerationState climb = startNormalClimb(scope, owner);
        var session = climb.occurrenceId();
        helper.assertTrue(climb.isMergedClimb() && session != null,
                "The Time System did not start the merged climb");
        // Skip the long buildup; the final climb tick still decides and starts the real crossing.
        advanceTo(scene, climb, TimeAccelerationService.TOP_PHASE_START
                + MadeInHeavenServerConfig.universe().topPhaseHoldTicks());
        int crossingTick = scene.server.getTickCount();
        TimeAccelerationService.tick(scene.server);

        CriticalPointPayload cosmic = CriticalPointService.snapshot(scene.data);
        helper.assertTrue(!climb.hasSession() && cosmic.phase() == Phase.COSMIC && cosmic.elapsedTicks() == 0
                        && session.equals(cosmic.session()) && scene.data.resetCount() == 0,
                "The last merged climb tick did not start COSMIC before the reset was counted");
        helper.assertTrue(affected.getInventory().isEmpty(), "The Time System crossing did not clear items on COSMIC entry");

        helper.runAfterDelay(201, () -> {
            CriticalPointPayload finished = latest(scene, owner);
            helper.assertTrue(finished.phase() == Phase.INACTIVE && session.equals(finished.session())
                            && finished.phaseStartTick() == crossingTick + CriticalPointService.END_TICK
                            && scene.data.resetCount() == 1 && scene.data.epoch() == 0 && !scene.data.cutDone()
                            && scene.data.stage() == UniverseStage.NONE && at(owner, destination)
                            && owner.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET),
                    "The merged reset did not commit once at WHITE completion and arrive at the personal spawn");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihCriticalLimit", timeoutTicks = 40)
    public static void mihCriticalCrossingRetainsEffectOnlyLimit(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            UniverseGate.forceMultiplayerForTests(true);
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withLimits(1, -1));
            ServerPlayer owner = scene.madeInHeaven("flow-cap");
            TimeAccelerationState climb = new TimeAccelerationState();
            climb.beginMergedClimb(owner.getUUID());
            scene.data.advanceEpoch(1L, 0L, 1L);
            UniverseResetService.onClimbEnd(owner, climb);
            owner.setAirSupply(200);
            owner.doTick();
            helper.assertTrue(scene.data.cinematicKind() == CinematicKind.EFFECT_ONLY && !scene.data.criticalInProgress()
                            && owner.getAirSupply() > 200 && scene.data.resetCount() == 1,
                    "A capped new climb did not stay on the old EFFECT_ONLY path with ordinary breathing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihLegacyExemptionNotice", timeoutTicks = 40)
    public static void mihLegacyCutNotifiesOnlyActualExemptPlayers(GameTestHelper helper) {
        TestScope scope = new TestScope(helper);
        Scene scene = scope.scene;
        registerImmunities();
        ServerPlayer owner = scene.madeInHeaven("flow-old-owner");
        ServerPlayer exempt = scene.player("flow-old-exempt", new Vec3(3.5, 2.0, 1.5), true);
        exempt.addTag(EXEMPT);
        Vec3 original = exempt.position();
        List<UniverseResetExemptionEvent> notices = new ArrayList<>();
        scope.listen(UniverseResetExemptionEvent.class, notices::add);
        long crossing = scene.level.getGameTime();
        scene.runToCut(owner, 20_000L, Set.of());
        helper.assertTrue(notices.size() == 1 && notices.getFirst().getPlayer() == exempt
                        && notices.getFirst().getSource().equals(MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME))
                        && notices.getFirst().getOwnerId().equals(owner.getUUID())
                        && notices.getFirst().getOwnerName().equals(owner.getName())
                        && notices.getFirst().getEpoch() == 1 && notices.getFirst().getRewindPoint() == crossing
                        && exempt.position().equals(original),
                "The legacy cut did not notify exactly the player whose rewind it skipped at the recorded cut point");
        UniverseResetService.tick(scene.server);
        helper.assertTrue(notices.size() == 1, "A completed legacy cut posted its exemption again");
        helper.succeed();
    }

    private static void registerImmunities() {
        if (REGISTERED.compareAndSet(false, true)) {
            TimeImmunities.register(MadeInHeavenAddon.id("gametest_merged_climb"), (entity, question, point) -> switch (question) {
                case SHARES_ACCELERATION -> entity.getTags().contains(SHARED);
                case EXEMPT_FROM_SLOW, EXEMPT_FROM_REWIND -> entity.getTags().contains(EXEMPT);
            });
        }
    }

    private static TimeAccelerationState startNormalClimb(TestScope scope, ServerPlayer owner) {
        Scene scene = scope.scene;
        TimeAccelerationMode previous = MadeInHeavenServerConfig.accelerationMode();
        MadeInHeavenServerConfig.ACCELERATION_MODE.set(TimeAccelerationMode.OTHERS_FALL_BEHIND);
        scope.cleanup.add(() -> MadeInHeavenServerConfig.ACCELERATION_MODE.set(previous));
        StandPower power = StandPower.get(owner);
        scene.helper.assertTrue(MadeInHeavenAddon.MADE_IN_HEAVEN.get().summon(owner, power)
                        && TimeAccelerationService.start(owner), "Setup: real Time System start was not admitted");
        MadeInHeavenAddon.MADE_IN_HEAVEN.get().forceUnsummon(owner, power);
        return MadeInHeavenAddon.accelerationState(scene.level);
    }

    private static void advanceTo(Scene scene, TimeAccelerationState state, int counter) {
        while (state.tickCounter() < counter - 1) {
            state.advance(1 + state.tickCounter() / TimeAccelerationService.LEGACY_PHASE_TICKS);
        }
        TimeAccelerationService.tick(scene.server);
        scene.helper.assertTrue(state.tickCounter() == counter, "Setup: could not advance the real climb to " + counter);
    }

    private static float chunkRate(ServerPlayer player) {
        var chunk = player.chunkPosition();
        return LevelTimeRates.rateAt(LevelTimeRates.Channel.RANDOM_TICKS, player.serverLevel(), chunk.x, chunk.z);
    }

    private static void input(ServerPlayer player, float forward) {
        PlayerMovementInputData.handleServerboundPacket(new ClPlayerMovementInputPacket(player.getId(), 0.0F,
                forward, false, false, false), player);
    }

    private static void move(ServerPlayer player) {
        player.setPos(player.getX() + 0.01, player.getY(), player.getZ());
    }

    private static void prepareRespawns(TestScope scope, ServerPlayer owner, ServerPlayer anchor, ServerPlayer fallback) {
        Scene scene = scope.scene;
        BlockPos bed = scene.helper.absolutePos(new BlockPos(1, 8, 4));
        safeFloor(scope, scene.level, bed);
        var bedState = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        scope.set(scene.level, bed, bedState.setValue(BedBlock.PART, BedPart.HEAD));
        scope.set(scene.level, bed.west(), bedState.setValue(BedBlock.PART, BedPart.FOOT));
        owner.setRespawnPosition(Level.OVERWORLD, bed, 90.0F, false, false);
        ServerLevel nether = Objects.requireNonNull(scene.server.getLevel(Level.NETHER));
        BlockPos anchorPos = new BlockPos(-5, 80, -5);
        safeFloor(scope, nether, anchorPos);
        scope.set(nether, anchorPos, Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(RespawnAnchorBlock.CHARGE, 2));
        anchor.setRespawnPosition(Level.NETHER, anchorPos, 20.0F, false, false);
        BlockPos invalid = bed.above(2);
        scope.set(scene.level, invalid, Blocks.AIR.defaultBlockState());
        fallback.setRespawnPosition(Level.OVERWORLD, invalid, 0.0F, false, false);
    }

    private static void safeFloor(TestScope scope, ServerLevel level, BlockPos center) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                BlockPos pos = center.offset(x, 0, z);
                scope.set(level, pos.below(), Blocks.STONE.defaultBlockState());
                scope.set(level, pos, Blocks.AIR.defaultBlockState());
                scope.set(level, pos.above(), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static DimensionTransition target(ServerPlayer player) {
        return player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
    }

    private static boolean at(ServerPlayer player, DimensionTransition transition) {
        return player.serverLevel() == transition.newLevel() && player.position().distanceToSqr(transition.pos()) < 1.0E-4;
    }

    private static CriticalPointPayload latest(Scene scene, ServerPlayer player) {
        return scene.listener(player).criticalSnapshots.getLast();
    }

    private static void assertCriticalCodec(GameTestHelper helper, Scene scene, CriticalPointPayload snapshot) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.server.registryAccess());
        try {
            CriticalPointPayload.STREAM_CODEC.encode(buffer, snapshot);
            helper.assertTrue(snapshot.equals(CriticalPointPayload.STREAM_CODEC.decode(buffer)),
                    "The critical snapshot did not survive a wire round trip");
        }
        finally {
            buffer.release();
        }
    }

    private static final class TestScope implements GameTestListener {
        final Scene scene;
        final List<Runnable> cleanup = new ArrayList<>();
        private final Map<ServerLevel, Map<BlockPos, BlockState>> blocks = new LinkedHashMap<>();

        TestScope(GameTestHelper helper) {
            scene = new Scene(helper);
            helper.testInfo.addListener(this);
        }

        <T extends Entity> T spawn(EntityType<T> type, Vec3 pos) {
            T entity = Objects.requireNonNull(type.create(scene.level));
            entity.setPos(pos);
            cleanup.add(entity::discard);
            scene.helper.assertTrue(scene.level.addFreshEntity(entity), "Setup: could not add " + type);
            return entity;
        }

        Cow cow(Vec3 relative) {
            Cow cow = spawn(EntityType.COW, scene.helper.absoluteVec(relative));
            cow.setNoAi(true);
            cow.setNoGravity(true);
            return cow;
        }

        void set(ServerLevel level, BlockPos pos, BlockState block) {
            blocks.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).putIfAbsent(pos, level.getBlockState(pos));
            level.setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }

        <T extends net.neoforged.bus.api.Event> void listen(Class<T> type, Consumer<T> listener) {
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, listener);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(listener));
        }

        private void close() {
            cleanup.reversed().forEach(Runnable::run);
            scene.close();
            blocks.forEach((level, positions) -> positions.forEach((pos, state) -> level.setBlock(pos, state,
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)));
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
    }
}
