package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenGameEvents;
import rotp.addons.madeinheaven.flight.FlightChunkSkip;
import rotp.addons.madeinheaven.flight.FlightChunkLandingGameTests;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.network.FlightChunkSkipPayloads.Kind;
import rotp.addons.madeinheaven.network.FlightChunkSkipPayloads.Notice;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;
import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.api.world.FlightChunkDemand;
import rotp.core.api.world.FlightChunkDemand.LandingDemand;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class FlightChunkSkipGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final FlightChunkSkip SKIP = FlightChunkSkip.INSTANCE;
    private static final String FROZEN = "rotp_mih_flight_test_freeze";

    private FlightChunkSkipGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightAdmission")
    public static void flightRequiresPreferenceHeightAndAcceptedTicks(GameTestHelper helper) {
        Fixture flight = new Fixture(helper, false);
        flight.height(flight.scene.level.getMaxBuildHeight() + 16.0);
        flight.moveForThreeTicks(1);
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(flight.listener.notice(Kind.OFFER) == null, "A preference was inferred without an opt-in");
            SKIP.preference(flight.player, true);
            flight.height(flight.scene.level.getMaxBuildHeight());
        });
        flight.moveForThreeTicks(5);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(flight.listener.notice(Kind.OFFER) == null, "Skipping started at the build limit");
            flight.height(flight.scene.level.getMaxBuildHeight() + 16.0);
            for (int i = 0; i < 3; i++) {
                flight.nativeMove(8.0);
            }
        });
        helper.runAfterDelay(9, () -> helper.assertTrue(flight.listener.notice(Kind.OFFER) == null,
                "Three packets in one world tick filled the three-tick entry threshold"));
        flight.moveForThreeTicks(11);
        helper.runAfterDelay(14, () -> {
            flight.acceptOffer();
            Vec3 anchor = flight.player.position();
            var section = flight.player.getLastSectionPos();
            var view = flight.player.getChunkTrackingView();
            flight.listener.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(anchor.x + 16.0, anchor.y, anchor.z, false));
            flight.player.move(MoverType.PISTON, new Vec3(1.0, 0.0, 0.0));
            helper.assertTrue(flight.player.position().equals(anchor) && flight.player.getLastSectionPos().equals(section)
                            && flight.player.getChunkTrackingView().equals(view),
                    "Native packets or entity motion moved the anchored player source");
            flight.player.hurt(flight.player.damageSources().genericKill(), 5.0F);
            flight.player.knockback(1.0, 1.0, 0.0);
            helper.assertTrue(flight.player.getHealth() == flight.player.getMaxHealth()
                            && flight.player.getDeltaMovement().equals(Vec3.ZERO) && SKIP.holdsBody(flight.player),
                    "Damage or knockback removed the anchored body's protection");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightMovementAuthority")
    public static void flightHandsBackBeforeTimeEraseSamplesAndUsesMovementPermission(GameTestHelper helper) {
        Fixture flight = new Fixture(helper, false);
        EntityTimeRates.registerPersonalClock(MadeInHeavenAddon.id("flight_test_clock"),
                entity -> entity.getTags().contains(FROZEN) ? 0.0F : Float.NaN);
        flight.enter(() -> {
            Vec3 anchor = flight.player.position();
            ChunkPos chunk = flight.player.chunkPosition();
            flight.player.addTag(FROZEN);
            helper.assertTrue(!PlayerFlightTransit.movementPermitted(flight.player, chunk),
                    "Personal freeze still gave the flyer movement authority");
            flight.player.removeTag(FROZEN);
            TimeStopState stopped = flight.scene.level.getData(ModDataAttachmentTypes.TIME_STOP);
            int id = 774053;
            ServerPlayer eraser = flight.scene.player("FlightEraseTime", new Vec3(2.5, 4.0, 2.5), false);
            helper.assertTrue(stopped.tryPutInstance(new TimeStopState.Instance(id, 40, 40, chunk, 2,
                    eraser.getId(), "the_world")), "Setup: time stop was rejected");
            try {
                helper.assertTrue(!PlayerFlightTransit.movementPermitted(flight.player, chunk),
                        "A covered stopped-time chunk still gave the flyer movement authority");
            } finally {
                stopped.removeInstance(id);
            }
            flight.sample(anchor.add(8.0, 0.0, 0.0), false);
            helper.assertTrue(SKIP.holdsBody(flight.player), "Setup: movement permission did not return after the stop");
            helper.assertTrue(TimeEraseStartEvent.post(eraser, 40), "Setup: the erase was vetoed");
            helper.assertTrue(!SKIP.holdsBody(flight.player) && flight.player.position().equals(anchor)
                            && flight.listener.notice(Kind.FINISH) != null,
                    "The erase's first sample would still see an active pre-commit flight");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightAcceptedDisplacement")
    public static void flightCoastingFeedsThoughtAndStamina(GameTestHelper helper) {
        Fixture flight = new Fixture(helper, true);
        TimeAccelerationState climb = MadeInHeavenAddon.accelerationState(flight.scene.level);
        while (climb.tickCounter() < 1000) {
            climb.advance(1 + climb.tickCounter() / TimeAccelerationService.LEGACY_PHASE_TICKS);
        }
        flight.enter(() -> {
            Vec3 anchor = flight.player.position();
            for (int i = 1; i <= 14; i++) {
                Vec3 sample = anchor.add(8.0 * i, 0.0, 0.0);
                helper.runAfterDelay(i, () -> flight.sample(sample, false));
            }
            helper.runAfterDelay(15, () -> {
                helper.assertTrue(flight.player.position().equals(anchor) && flight.player.getDeltaMovement().equals(Vec3.ZERO)
                        && flight.player.isFallFlying(), "Setup: there is no anchored coasting glider");
                StandPower power = StandPower.get(flight.player);
                power.tick(); // nothing booked before is left
                power.setStamina(power.getMaxStamina() * 0.5F);
                float before = power.getStamina();
                float expected = flight.player.getSpeed() * 5.0F;
                helper.assertTrue(!power.isStaminaInfinite() && expected > 0.0F && before > expected,
                        "Setup: the glider has no finite stamina charge");
                TimeAccelerationService.ownerTick(flight.player, climb.phase());
                boolean thought = TimeFlowFields.activeThoughtTrigger(flight.scene.server) == null;
                helper.assertTrue(power.getStamina() == before,
                        "The movement was taken before the bar's own tick: " + before + " -> " + power.getStamina());
                float gain = power.getStaminaTickGain();
                power.tick();
                boolean charged = Math.abs(before + gain - power.getStamina() - expected) < 0.01F;
                helper.assertTrue(thought && charged, "A coasting glider lost its displacement: thought clear="
                        + thought + ", one stamina charge=" + charged);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightCommitBoundary", timeoutTicks = 130)
    public static void flightLocksLegalSpeedApproachAndKeepsCommittedBody(GameTestHelper helper) {
        Fixture flight = new Fixture(helper, false);
        Set<ChunkPos> candidates = new HashSet<>();
        boolean[] ready = { false };
        flight.cleanup.add(FlightChunkDemand.register(MadeInHeavenAddon.id("flight_test_approach"), new FlightChunkDemand.Provider() {
            @Override
            public LandingDemand landingDemand(ServerLevel level, ChunkPos center) {
                candidates.add(center);
                return new LandingDemand(List.of(), ready[0]);
            }
        })::close);
        flight.enter(() -> {
            Vec3 anchor = flight.player.position();
            flight.sample(anchor.add(8.0, -1.0, 0.0), true);
            helper.runAfterDelay(5, () -> {
                ChunkPos expected = new ChunkPos(BlockPos.containing(anchor.add(56.0, 0.0, 0.0)));
                helper.assertTrue(flight.player.position().equals(anchor) && flight.listener.notice(Kind.COMMIT) == null
                                && candidates.equals(Set.of(expected)),
                        "Legal-speed landing intent kept changing the candidate: " + candidates);
                FlightChunkLandingGameTests.awaitPrepared(helper, expected);
                ready[0] = true;
            });
            helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(flight.listener.notice(Kind.COMMIT) != null, "Waiting for the landing commit"))
                    .thenExecute(() -> {
                        Notice commit = flight.listener.notice(Kind.COMMIT);
                        Vec3 destination = flight.player.position();
                        helper.assertTrue(!destination.equals(anchor) && commit.center().equals(flight.player.chunkPosition())
                                        && flight.listener.teleports.size() == 1
                                        && flight.listener.teleports.getFirst().getId() == commit.teleportId(),
                                "The native teleport did not commit the real player once");
                        SKIP.clientReady(flight.player, flight.id, commit.teleportId());
                        SKIP.interrupt(flight.player);
                        helper.assertTrue(flight.player.position().equals(destination) && flight.listener.notice(Kind.FINISH) == null,
                                "An interruption returned the committed player or released the view before vanilla ACK");
                        flight.listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(commit.teleportId() + 1));
                    })
                    .thenIdle(2)
                    .thenExecute(() -> {
                        helper.assertTrue(flight.listener.notice(Kind.FINISH) == null,
                                "Chunk receipt and a different teleport's ACK released the view");
                        flight.listener.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(
                                flight.listener.notice(Kind.COMMIT).teleportId()));
                    })
                    .thenWaitUntil(() -> helper.assertTrue(flight.listener.notice(Kind.FINISH) != null, "Waiting for the matching ACK release"))
                    .thenSucceed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightLogout")
    public static void flightLogoutSavesTheLiveBodyAndNativeMotionState(GameTestHelper helper) {
        Fixture flight = new Fixture(helper, true);
        flight.enter(() -> {
            Vec3 anchor = flight.player.position();
            flight.sample(anchor.add(8.0, 0.0, 0.0), false);
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(flight.player.isFallFlying() && SKIP.holdsBody(flight.player), "Setup: the glider is not anchored");
                MadeInHeavenGameEvents.onPlayerLogout(new PlayerEvent.PlayerLoggedOutEvent(flight.player));
                CompoundTag saved = flight.player.saveWithoutId(new CompoundTag());
                var position = saved.getList("Pos", Tag.TAG_DOUBLE);
                var motion = saved.getList("Motion", Tag.TAG_DOUBLE);
                helper.assertTrue(position.getDouble(0) == anchor.x && position.getDouble(1) == anchor.y
                                && position.getDouble(2) == anchor.z && motion.getDouble(0) == 0.0
                                && motion.getDouble(1) == 0.0 && motion.getDouble(2) == 0.0
                                && saved.getFloat("FallDistance") == 0.0F && !saved.getBoolean("FallFlying")
                                && !saved.getCompound("abilities").getBoolean("mayfly") && !SKIP.holdsBody(flight.player),
                        "Logout did not save the live anchor with clean motion and the original flight abilities");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihFlightRespawnIdentity")
    public static void flightPreferenceSurvivesReplacementEntityIdAssignment(GameTestHelper helper) {
        Fixture owner = new Fixture(helper, false);
        ServerPlayer replacement = owner.scene.player("MiHFlightRespawn", new Vec3(2.5, 4.0, 2.5), false);
        new Listener(replacement);
        int temporaryId = replacement.getId();
        SKIP.preference(owner.player, true);
        try {
            MadeInHeavenGameEvents.onPlayerClone(new PlayerEvent.Clone(replacement, owner.player, true));
            // Vanilla publishes Clone during restoreFrom, then assigns the old player's network entity ID.
            replacement.setId(owner.player.getId());
            SKIP.tickEnd(owner.scene.server);
        } finally {
            replacement.setId(temporaryId);
            SKIP.logout(replacement);
        }
        helper.succeed();
    }

    private static final class Fixture implements GameTestListener {
        final GameTestHelper helper;
        final Scene scene;
        final ServerPlayer player;
        final Listener listener;
        final List<Runnable> cleanup = new ArrayList<>();
        long id;
        long sequence;

        Fixture(GameTestHelper helper, boolean gliding) {
            this.helper = helper;
            scene = new Scene(helper);
            player = scene.madeInHeaven("MiHFlightTest");
            helper.testInfo.addListener(this);
            listener = new Listener(player);
            if (gliding) {
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                player.startFallFlying();
            } else {
                player.setGameMode(GameType.CREATIVE);
                player.getAbilities().flying = true;
            }
            helper.assertTrue(TimeAccelerationService.startByFate(player, TimeAccelerationMode.WORLD_ACCELERATES, true),
                    "Setup: the MiH climb did not start");
        }

        void height(double y) {
            player.moveTo(player.getX(), y, player.getZ());
            player.setOnGround(false);
            scene.level.getChunkSource().move(player);
            listener.resetPosition();
        }

        void nativeMove(double x) {
            Vec3 target = player.position().add(x, 0.0, 0.0);
            listener.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(target.x, target.y, target.z, false));
            helper.assertTrue(player.position().equals(target), "Setup: vanilla refused the measured move");
        }

        void moveForThreeTicks(int delay) {
            for (int i = 0; i < 3; i++) {
                helper.runAfterDelay(delay + i, () -> nativeMove(8.0));
            }
        }

        void enter(Runnable continuation) {
            SKIP.preference(player, true);
            height(scene.level.getMaxBuildHeight() + 32.0);
            moveForThreeTicks(1);
            helper.runAfterDelay(4, () -> {
                acceptOffer();
                continuation.run();
            });
        }

        void acceptOffer() {
            Notice offer = listener.notice(Kind.OFFER);
            helper.assertTrue(offer != null, "Setup: three accepted fast ticks made no offer");
            id = offer.session();
            SKIP.acceptOffer(player, id, player.position());
            helper.assertTrue(SKIP.holdsBody(player) && listener.notice(Kind.BEGIN) != null, "Setup: flight did not begin");
        }

        void sample(Vec3 position, boolean land) {
            SKIP.sample(player, id, ++sequence, position, 0.0F, 0.0F, land);
        }

        private void close() {
            SKIP.logout(player);
            cleanup.forEach(Runnable::run);
            scene.close();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
    }

    private static final class Listener extends ServerGamePacketListenerImpl {
        final List<Notice> notices = new ArrayList<>();
        final List<ClientboundPlayerPositionPacket> teleports = new ArrayList<>();

        Listener(ServerPlayer player) {
            this(player, new Connection(PacketFlow.SERVERBOUND));
        }

        private Listener(ServerPlayer player, Connection connection) {
            super(player.getServer(), connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            new EmbeddedChannel(connection);
        }

        @Override
        public boolean hasChannel(CustomPacketPayload.Type<?> type) {
            return type.equals(Notice.TYPE);
        }

        @Override public void send(Packet<?> packet) { capture(packet); }
        @Override public void send(Packet<?> packet, PacketSendListener listener) { capture(packet); }

        private void capture(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof Notice notice) {
                notices.add(notice);
            } else if (packet instanceof ClientboundPlayerPositionPacket teleport) {
                teleports.add(teleport);
            }
        }

        Notice notice(Kind kind) {
            return notices.reversed().stream().filter(notice -> notice.kind() == kind).findFirst().orElse(null);
        }
    }
}
