package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrTimeStopMovementGrantPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.subsystems.timestop.TimeStopVehicles;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopMovementAuthorityGameTests {
    private static final PowerSkillUnlocks.Owner UNLOCKS =
            PowerSkillUnlocks.register(JojoMod.resLoc("time_stop_movement_authority_gametest"));

    private TimeStopMovementAuthorityGameTests() {}

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void carriedEffectCannotGrantTravelInTheDestinationStop(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerLevel destination = origin.getServer().getLevel(Level.NETHER);
        helper.assertTrue(destination != null, "Fixture needs the Nether");
        ServerPlayer caster = timeStopPlayer(helper);
        var from = origin.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var to = destination.getData(ModDataAttachmentTypes.TIME_STOP.get());
        BlockPos cell = GameTestChunkTickets.offGridCell(helper, 58).atY(112);
        double x = cell.getX() + 0.5;
        double z = cell.getZ() + 0.5;
        ChunkPos there = new ChunkPos(cell);
        int foreignId = -8_300_001;
        Vec3 home = caster.position();
        try {
            caster.addEffect(effect(120));
            helper.assertTrue(from.tryPutInstance(new TimeStopState.Instance(caster.getId(),
                    120, 120, caster.chunkPosition(), 1, caster.getId(), "transfer_test")), "Origin stop was refused");
            helper.assertTrue(TimeStopTravel.gravityOff(caster), "The origin stop did not grant travel");
            helper.assertTrue(to.tryPutInstanceHeldWithoutUser(new TimeStopState.Instance(foreignId,
                    120, 120, there, 1, -1, "transfer_test")), "Destination stop was refused");
            helper.assertTrue(caster.changeDimension(new DimensionTransition(destination,
                    new Vec3(x, cell.getY(), z), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == caster
                    && caster.level() == destination, "Native dimension transfer did not complete");
            helper.assertTrue(caster.hasEffect(ModStatusEffects.TIME_STOP) && from.getInstance(caster.getId()).isPresent(),
                    "Fixture must keep the origin effect and the independent origin stop");
            helper.assertTrue(TimeStopTravel.beginMove(caster) == null,
                    "The origin effect granted gravity-free travel in the destination stop");
            long originalSegment = from.getMovementSegmentToken(from.getInstance(caster.getId()).orElseThrow());
            helper.assertTrue(caster.changeDimension(new DimensionTransition(origin,
                    home, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == caster
                    && caster.level() == origin, "Native return transfer did not complete");
            var regained = TimeStopTravel.beginMove(caster);
            helper.assertTrue(regained != null && regained.segment() == originalSegment,
                    "Returning to the still-live owned stop lost its gravity grant");
            double height = caster.getY();
            caster.setOnGround(false);
            caster.setDeltaMovement(0, -0.25, 0);
            caster.travel(Vec3.ZERO);
            helper.assertTrue(Math.abs(caster.getY() - height) < 1.0E-6,
                    "The recovered grant did not restore native hover");
            helper.assertTrue(caster.changeDimension(new DimensionTransition(destination,
                    new Vec3(x, cell.getY(), z), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == caster
                    && caster.level() == destination, "Second native arrival did not complete");
            helper.assertTrue(!TimeStopTravel.gravityOff(caster), "Restored origin permission leaked into the foreign stop");
            helper.assertTrue(caster.addEffect(effect(180)), "A fresh destination effect was refused");
            helper.assertTrue(TimeStopTravel.gravityOff(caster), "An actual destination grant must allow travel");
        }
        finally {
            from.removeInstance(caster.getId());
            to.removeInstance(foreignId);
            caster.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void nonOwnerGrantUsesTheRemainingOriginalOverlap(GameTestHelper helper) {
        ServerPlayer mover = timeStopPlayer(helper);
        try {
            GameTestTimeStops.Held first = GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 100);
            GameTestTimeStops.Held second = GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 80);
            mover.addEffect(effect(100));
            helper.assertTrue(TimeStopState.getMovementStop(mover).id() == first.id, "Foreign-only grant did not select longest original stop");
            first.release();
            helper.assertTrue(TimeStopState.getMovementStop(mover).id() == second.id, "Remaining authorized overlap lost the grant");
            GameTestTimeStops.hold(helper, mover.chunkPosition(), 1, 90);
            second.release();
            helper.assertTrue(mover.hasEffect(ModStatusEffects.TIME_STOP) && !TimeStopTravel.gravityOff(mover),
                    "A later segment inherited an unrelated effect grant");
        }
        finally {
            mover.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void localCountdownCannotEndPhysicsBeforeServerRemoval(GameTestHelper helper) {
        var observer = EntityType.PIG.create(helper.getLevel());
        helper.assertTrue(observer != null, "Could not create the physics fixture");
        observer.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        int id = 8_300_003;
        ChunkPos center = observer.chunkPosition();
        var opening = new TimeStopState.Instance(id, 2, 2, center, 1, -1, "lag_test").withStartupDelay(1);
        var initialSegment = new TimeStopState.ClientSegment(TimeStopState.SegmentPresentation.FULL_OPENING, 31);
        TimeStopState.putClientInstance(helper.getLevel(), opening, initialSegment);
        try {
            helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer), "Setup did not freeze client physics");
            for (int i = 0; i < 5; i++) {
                TimeStopState.tickClientInstances();
            }
            helper.assertTrue(TimeStopState.getClientDisplayInstance(center).isEmpty(), "Local presentation did not expire");
            helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer),
                    "Client countdown ended physics before the server removed the segment");
            helper.assertTrue(TimeStopState.getClientPhysicsInstance(helper.getLevel(), id).orElseThrow().isStartupSettling(),
                    "Local countdown advanced the authoritative opening state");
            TimeStopState.putClientInstance(helper.getLevel(), opening.tickDown(), initialSegment);
            helper.assertTrue(!TimeStopState.getClientPhysicsInstance(helper.getLevel(), id).orElseThrow().isStartupSettling(),
                    "The authoritative opening update did not release the legacy float gate");
        }
        finally {
            TimeStopState.removeClientInstance(id);
        }
        helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(observer), "Authoritative removal did not release client physics");
        TimeStopState.putClientInstance(helper.getLevel(), new TimeStopState.Instance(id, 2, 2, center, 1, -1, "swift_test"),
                new TimeStopState.ClientSegment(TimeStopState.SegmentPresentation.SWIFT_STEADY, 32));
        helper.assertTrue(TimeStopState.shouldFreezeClientEntity(observer), "Swift did not restart physics");
        TimeStopState.bindClientPhysicsLevel(null);
        helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(observer), "Old client level retained physics after detaching");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
    public static void overlappingGrantedStopsUseJointChestBoatCoverage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        ServerPlayer driver = timeStopPlayer(helper);
        ChestBoat boat = EntityType.CHEST_BOAT.create(level);
        ModConfigSpec.ConfigValue<Object> mode = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Time Stop", "ownerVehicleMode"));
        Object previous = mode.get();
        int olderId = -8_300_011;
        int jointId = -8_300_012;
        int ungrantedId = -8_300_013;
        try {
            helper.assertTrue(boat != null, "Fixture could not create a chest boat");
            ChunkPos seed = driver.chunkPosition();
            double seam = seed.getMinBlockX() + 16;
            boat.moveTo(seam - 0.08, driver.getY() + 3, seed.getMiddleBlockZ() + 0.5, -90, 0);
            helper.assertTrue(level.addFreshEntity(boat) && driver.startRiding(boat, true)
                    && boat.getControllingPassenger() == driver, "Fixture could not seat the sole chest-boat driver");
            boat.positionRider(driver);
            ChunkPos driverChunk = driver.chunkPosition();
            ChunkPos boatChunk = boat.chunkPosition();
            helper.assertTrue(driverChunk.x == boatChunk.x + 1 && driverChunk.z == boatChunk.z,
                    "Chest boat and its actual rider did not straddle the chunk boundary");

            var older = new TimeStopState.Instance(olderId, 150, 150, driverChunk, 1, -1, "aged_overlap");
            var joint = new TimeStopState.Instance(jointId, 100, 100, boatChunk, 2, -1, "aged_overlap");
            helper.assertTrue(state.tryPutInstanceHeldWithoutUser(older) && state.tryPutInstanceHeldWithoutUser(joint),
                    "Fixture refused overlapping stops");
            driver.addEffect(effect(180));
            helper.assertTrue(state.getInstances().stream().noneMatch(stop -> stop.userId() == driver.getId()),
                    "Fixture needs a foreign-only driver");
            TimeStopState.putClientInstance(level, older, clientDescriptor(state, older));
            TimeStopState.putClientInstance(level, joint, clientDescriptor(state, joint));
            TimeStopState.putClientMovementGrant(level, driver.getId(),
                    List.of(state.getMovementSegmentToken(older), state.getMovementSegmentToken(joint)));
            TimeStopVehicleGameTests.setModeAndSync(helper, mode, (Enum<?>) mode.getDefault(), "CONTROLLED_MOUNTS");

            helper.assertTrue(state.tryPutInstanceHeldWithoutUser(older.withTiming(60, 150)),
                    "Fixture could not model an older server countdown");
            helper.assertTrue(TimeStopState.getMovementStop(driver).id() == joint.id()
                    && TimeStopState.getClientPhysicsInstance(level, older.id()).orElseThrow().ticksLeft() > joint.ticksLeft(),
                    "Fixture needs opposing remaining-time rankings");
            helper.assertTrue(TimeStopVehicles.canMoveOnServer(state, boat) && TimeStopVehicles.canMoveOnClient(boat),
                    "The client and server did not both admit the shared covering grant");

            helper.assertTrue(state.tryPutInstanceHeldWithoutUser(older.withTiming(130, 150)),
                    "Fixture could not invert the remaining-time ranking");
            helper.assertTrue(TimeStopVehicles.canMoveOnServer(state, boat) && TimeStopVehicles.canMoveOnClient(boat),
                    "A longer driver-only grant hid a shorter grant covering both driver and chest boat");

            var ungranted = new TimeStopState.Instance(ungrantedId, 160, 160, boatChunk, 2, -1, "late_ungranted");
            helper.assertTrue(state.tryPutInstanceHeldWithoutUser(ungranted), "Fixture refused the late unrelated stop");
            TimeStopState.putClientInstance(level, ungranted, clientDescriptor(state, ungranted));
            state.removeInstance(jointId);
            TimeStopState.removeClientInstance(jointId);
            helper.assertTrue(state.shouldFreeze(boat) && TimeStopState.shouldFreezeClientEntity(boat),
                    "Ending the jointly covering grant left the mount mobile through an unrelated stop");
        }
        finally {
            TimeStopState.putClientMovementGrant(level, driver.getId(), null);
            TimeStopState.removeClientInstance(olderId);
            TimeStopState.removeClientInstance(jointId);
            TimeStopState.removeClientInstance(ungrantedId);
            state.removeInstance(olderId);
            state.removeInstance(jointId);
            state.removeInstance(ungrantedId);
            if (boat != null) {
                boat.discard();
            }
            driver.discard();
            mode.set(previous);
            JojoModConfig.resetSyncedConfig();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = GameTestBatches.WORLD_MOVEMENT_GRANTS)
    public static void returningOwnedGrantReachesEveryTracker(GameTestHelper helper) {
        ServerLevel origin = helper.getLevel();
        ServerLevel other = origin.getServer().getLevel(Level.NETHER);
        helper.assertTrue(other != null, "Fixture needs the Nether");
        var from = origin.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var to = other.getData(ModDataAttachmentTypes.TIME_STOP.get());
        ChunkPos homeChunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        Vec3 home = new Vec3(homeChunk.getMiddleBlockX() + 0.5, helper.absolutePos(new BlockPos(0, 5, 0)).getY(),
                homeChunk.getMiddleBlockZ() + 0.5);
        Vec3 away = Vec3.atCenterOf(GameTestChunkTickets.offGridCell(helper, 61).atY(112));
        int foreignId = -8_300_021;
        var mode = JojoModConfig.COMMON_SPEC.getValues().<ModConfigSpec.ConfigValue<Object>>get(
                List.of("Stand settings", "Time Stop", "ownerVehicleMode"));
        Object previousMode = mode.get();
        try (GrantWatcher caster = new GrantWatcher(origin, "TS-caster");
                GrantWatcher first = new GrantWatcher(origin, "TS-tracker-a");
                GrantWatcher second = new GrantWatcher(origin, "TS-tracker-b")) {
            int casterId = caster.getId();
            List<ServerPlayer> pairingsBeforeGrant = new ArrayList<>();
            Consumer<PlayerEvent.StartTracking> whenPaired = event -> {
                if (event.getTarget() == caster && caster.level() == origin
                        && (event.getEntity() == first || event.getEntity() == second)
                        && !TimeStopTravel.gravityOff(caster)) {
                    pairingsBeforeGrant.add((ServerPlayer) event.getEntity());
                }
            };
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) {}
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) {
                    from.removeInstance(casterId);
                    to.removeInstance(foreignId);
                }
                @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
            });
            ChestBoat boat = null;
            try {
                first.join(home.add(-2, 0, 0));
                second.join(home.add(2, 0, 0));
                caster.join(home);
                grantTimeStopPower(helper, caster);
                var owned = new TimeStopState.Instance(casterId, 160, 160, homeChunk, 1, casterId, "grant_tracking");
                caster.addEffect(effect(160));
                helper.assertTrue(from.tryPutInstance(owned), "The owned stop was refused");
                helper.assertTrue(to.tryPutInstanceHeldWithoutUser(new TimeStopState.Instance(foreignId,
                        160, 160, new ChunkPos(BlockPos.containing(away)), 1, -1, "grant_tracking")),
                        "The foreign stop was refused");
                helper.assertTrue(caster.changeDimension(new DimensionTransition(other, away, Vec3.ZERO, 0, 0,
                        DimensionTransition.DO_NOTHING)) == caster && caster.level() == other,
                        "Caster did not reach the other dimension");
                helper.assertTrue(!TimeStopTravel.gravityOff(caster) && caster.latest(other, casterId) == null,
                        "A grant was sent to the unrelated destination");
                caster.grants.clear();
                first.grants.clear();
                second.grants.clear();

                NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, whenPaired);
                try {
                    helper.assertTrue(caster.changeDimension(new DimensionTransition(origin, home, Vec3.ZERO, 0, 0,
                            DimensionTransition.DO_NOTHING)) == caster && caster.level() == origin,
                            "Caster did not return to the owned stop");
                }
                finally {
                    NeoForge.EVENT_BUS.unregister(whenPaired);
                }
                helper.assertTrue(pairingsBeforeGrant.contains(first) && pairingsBeforeGrant.contains(second),
                        "Fixture did not pair both native trackers before grant restoration");
                GameTestChunkSending.assertTracks(helper, first, caster, "the returning caster");
                GameTestChunkSending.assertTracks(helper, second, caster, "the returning caster");
                for (GrantWatcher receiver : List.of(caster, first, second)) {
                    helper.assertTrue(receiver.latest(origin, casterId) != null
                            && List.of().equals(receiver.latest(origin, casterId).segments()),
                            "Restored owned-only grant did not reach " + receiver.getGameProfile().getName());
                }
                TimeStopState.putClientInstance(origin, owned, clientDescriptor(from, owned));
                TimeStopVehicleGameTests.setModeAndSync(helper, mode, (Enum<?>) mode.getDefault(), "CONTROLLED_MOUNTS");
                boat = EntityType.CHEST_BOAT.create(origin);
                helper.assertTrue(boat != null, "Fixture could not create the chest boat");
                boat.setPos(home);
                helper.assertTrue(origin.addFreshEntity(boat) && caster.startRiding(boat, true),
                        "Fixture could not mount the chest boat");
                helper.assertTrue(TimeStopVehicles.canMoveOnServer(from, boat), "Server did not admit the mounted caster");
                for (GrantWatcher viewer : List.of(first, second)) {
                    TimeStopState.putClientMovementGrant(origin, casterId, viewer.latest(origin, casterId).segments());
                    helper.assertTrue(TimeStopVehicles.canMoveOnClient(boat), "Received tracker grant did not wake the mount");
                }

                helper.assertTrue(caster.addEffect(effect(200)), "Movement effect refresh failed");
                assertGrant(helper, origin, casterId, List.of(from.getMovementSegmentToken(owned)), caster, first, second);
                helper.assertTrue(caster.removeEffect(ModStatusEffects.TIME_STOP), "Normal effect removal failed");
                assertGrant(helper, origin, casterId, null, caster, first, second);

                helper.assertTrue(caster.addEffect(effect(220)), "Movement effect recapture failed");
                assertGrant(helper, origin, casterId, List.of(from.getMovementSegmentToken(owned)), caster, first, second);
                caster.removeEffectNoUpdate(ModStatusEffects.TIME_STOP);
                assertGrant(helper, origin, casterId, null, caster, first, second);

                helper.assertTrue(caster.addEffect(effect(240)), "Movement effect recapture before replacement failed");
                assertGrant(helper, origin, casterId, List.of(from.getMovementSegmentToken(owned)), caster, first, second);
                caster.forceAddEffect(effect(250), null);
                helper.assertTrue(caster.hasEffect(ModStatusEffects.TIME_STOP) && !TimeStopTravel.gravityOff(caster),
                        "Raw replacement did not invalidate the old grant");
                assertGrant(helper, origin, casterId, null, caster, first, second);

                helper.assertTrue(caster.addEffect(effect(260)), "Movement effect recapture before reset failed");
                assertGrant(helper, origin, casterId, List.of(from.getMovementSegmentToken(owned)), caster, first, second);
                from.reset();
                assertGrant(helper, origin, casterId, null, caster, first, second);
            }
            finally {
                if (boat != null) {
                    boat.discard();
                }
                TimeStopState.putClientMovementGrant(origin, casterId, null);
                TimeStopState.removeClientInstance(casterId);
                from.removeInstance(casterId);
                to.removeInstance(foreignId);
                mode.set(previousMode);
                JojoModConfig.resetSyncedConfig();
            }
        }
        helper.succeed();
    }

    private static void assertGrant(GameTestHelper helper, ServerLevel level, int casterId,
            List<Long> expected, GrantWatcher... receivers) {
        for (GrantWatcher receiver : receivers) {
            TrTimeStopMovementGrantPacket latest = receiver.latest(level, casterId);
            helper.assertTrue(latest != null && Objects.equals(latest.segments(), expected),
                    "Movement grant update " + expected + " did not reach " + receiver.getGameProfile().getName());
        }
    }

    private static final class GrantWatcher extends ServerPlayer implements AutoCloseable {
        final List<TrTimeStopMovementGrantPacket> grants = new ArrayList<>();
        final EmbeddedChannel channel;

        GrantWatcher(ServerLevel level, String name) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            this.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {
                    record(packet);
                }
            };
        }

        void join(Vec3 position) {
            setPos(position);
            serverLevel().addNewPlayer(this);
            GameTestChunkSending.markSentAround(this);
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::record);
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof TrTimeStopMovementGrantPacket grant) {
                grants.add(grant);
            }
        }

        TrTimeStopMovementGrantPacket latest(ServerLevel level, int id) {
            return grants.reversed().stream().filter(grant -> grant.entityId() == id
                    && grant.dimension().equals(level.dimension().location())).findFirst().orElse(null);
        }

        @Override public void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }

    private static TimeStopState.ClientSegment clientDescriptor(TimeStopState state, TimeStopState.Instance stop) {
        return new TimeStopState.ClientSegment(TimeStopState.SegmentPresentation.FULL_OPENING, state.getMovementSegmentToken(stop));
    }

    private static MobEffectInstance effect(int duration) {
        return new MobEffectInstance(ModStatusEffects.TIME_STOP, duration, 0, false, false);
    }

    private static ServerPlayer timeStopPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "ts-auth-mock");
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
            @Override public boolean isControlledByLocalInstance() { return true; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 5, 1))));
        helper.assertTrue(level.addFreshEntity(player), "Could not track the motion mock");
        try {
            grantTimeStopPower(helper, player);
            return player;
        }
        catch (RuntimeException | Error failure) {
            GameTestPlayers.discardAfterFailedSetup(player);
            throw failure;
        }
    }

    private static void grantTimeStopPower(GameTestHelper helper, ServerPlayer player) {
        var power = PowerClass.STAND.attachGet(player);
        var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
        helper.assertTrue(stand != null && StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                == StandPowerTransitions.Status.APPLIED, "Fixture could not give Star Platinum");
        power.setResolveLevel(4);
        UNLOCKS.forceUnlock(power, "time_stop");
    }
}
