package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import io.netty.buffer.Unpooled;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.network.MummificationStagePayload;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMummificationGameTests {
    private static final int TIMEOUT = 100 + GameTestChunkTickets.WAIT_TICKS;
    private static final String RATES = "mummificationRecoveryRates";

    private D4CMummificationGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_deltas")
    public static void recoveryUsesTheCurrentStageRate(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            assertRecovery(helper, vessel, 800, 40);
            assertRecovery(helper, vessel, 1200, 40);
            assertRecovery(helper, vessel, 3600, 20);
            assertRecovery(helper, vessel, 7200, 10);
            assertRecovery(helper, vessel, 12000, 10);
            helper.assertTrue(D4CLoveTrainManga.mummificationStage(vessel) == 3,
                    "The first update after stage IV did not drop to stage III");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_times")
    public static void recoveryClearsEachStartingStageOnSchedule(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            int[] starts = {3599, 7199, 11999, 12000};
            int[] effectEnds = {60, 240, 720, 721};
            int[] exposureEnds = {90, 270, 750, 751};
            for (int i = 0; i < starts.length; i++) {
                setExposure(vessel, starts[i]);
                int stageZero = 0;
                int exposureZero = 0;
                for (int second = 1; second <= exposureEnds[i]; second++) {
                    D4CLoveTrainManga.update(vessel);
                    if (stageZero == 0 && !vessel.hasEffect(D4CAddon.MUMMIFICATION)) {
                        stageZero = second;
                    }
                    if (exposure(vessel) == 0) {
                        exposureZero = second;
                        break;
                    }
                }
                helper.assertTrue(stageZero == effectEnds[i] && exposureZero == exposureEnds[i],
                        "Recovery from stage " + (i + 1) + " cleared the effect at " + stageZero
                                + "s and exposure at " + exposureZero + "s");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_shallower")
    public static void shallowerStagesRecoverFaster(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            double stageOne = recoveryStep(vessel, 2000);
            double stageTwo = recoveryStep(vessel, 4200);
            double stageThree = recoveryStep(vessel, 8000);
            double stageFour = recoveryStep(vessel, 12000);
            helper.assertTrue(stageOne > stageTwo && stageTwo > stageThree && stageThree == stageFour,
                    "Stage rates were " + List.of(stageOne, stageTwo, stageThree, stageFour));
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_carrying")
    public static void recoveryOnlyStartsWhenTheCarrierIsReleased(GameTestHelper helper) {
        D4CLoveTrainMangaGameTests.withLinkedPlayerVessel(helper, (user, vessel) -> {
            setExposure(vessel, 2000);
            D4CLoveTrainManga.update(vessel);
            helper.assertTrue(exposure(vessel) == 2020, "Exposure did not grow while Love Train was active");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), user),
                    "Setup: Love Train did not end");
            D4CLoveTrainManga.update(vessel);
            helper.assertTrue(exposure(vessel) == 1980, "The released stage I carrier did not recover by 40 ticks");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_custom")
    public static void recoveryUsesCustomRatesAndPreservesFractions(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            ModConfigSpec.ConfigValue<Object> config = recoverySetting(helper);
            Object original = config.get();
            try {
                config.set(List.of(0.025, 0.25, 1, 1.5));
                assertRecovery(helper, vessel, 2000, 0.5);
                assertRecovery(helper, vessel, 4200, 5);
                assertRecovery(helper, vessel, 8000, 20);
                assertRecovery(helper, vessel, 12000, 30);
                setExposure(vessel, 1);
                D4CLoveTrainManga.update(vessel);
                helper.assertTrue(exposure(vessel) == 0.5, "Sub-stage fractional exposure was rounded away");
                D4CLoveTrainManga.update(vessel);
                helper.assertTrue(!vessel.getPersistentData().contains(D4CLoveTrainManga.EXPOSURE),
                        "Zero exposure was left in saved data");
            }
            finally {
                config.set(original);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_invalid")
    public static void invalidRecoveryConfigFallsBackWithOneWarning(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            ModConfigSpec.ConfigValue<Object> config = recoverySetting(helper);
            Object original = config.get();
            List<String> warnings = new ArrayList<>();
            Logger logger = (Logger) LogManager.getLogger(D4CConfig.class);
            AbstractAppender appender = new AbstractAppender("d4c-recovery-warning", null, null, true,
                    Property.EMPTY_ARRAY) {
                @Override
                public void append(LogEvent event) {
                    String message = event.getMessage().getFormattedMessage();
                    if (event.getLevel() == Level.WARN && message.contains(RATES)) {
                        warnings.add(message);
                    }
                }
            };
            appender.start();
            logger.addAppender(appender);
            try {
                for (Object invalid : List.of("bad", List.of(9, 9, 9), List.of(9, 9, 9, 9, 9),
                        List.of(9, 9, 9, 0), List.of(9, 9, -1, 9), List.of(9, Double.NaN, 9, 9),
                        List.of(9, 9, Double.POSITIVE_INFINITY, 9), List.of(9, 9, 9, "bad"))) {
                    config.set(invalid);
                    assertRecovery(helper, vessel, 2000, 40);
                    assertRecovery(helper, vessel, 4200, 20);
                    assertRecovery(helper, vessel, 8000, 10);
                    assertRecovery(helper, vessel, 12000, 10);
                }
                helper.assertTrue(warnings.size() == 1, "Invalid rates produced " + warnings.size() + " warnings");
            }
            finally {
                logger.removeAppender(appender);
                appender.stop();
                config.set(original);
                recoveryStep(vessel, 2000);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_vanilla_sync")
    public static void vanillaMobEffectsDoNotReachCreatureObservers(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            try (var early = new D4CRecordingServerPlayer(helper, "mummy-vanilla-early", vessel.position())) {
                track(helper, early, vessel);
                recoveryStep(vessel, 4200);
                helper.assertTrue(vessel.hasEffect(D4CAddon.MUMMIFICATION), "Setup: creature had no mob effect");
                helper.assertTrue(!receivedVanillaEffect(early, vessel), "Vanilla sent the stage change to an observer");
                try (var late = new D4CRecordingServerPlayer(helper, "mummy-vanilla-late", vessel.position())) {
                    track(helper, late, vessel);
                    helper.assertTrue(!receivedVanillaEffect(late, vessel), "Vanilla sent the stage in pairing data");
                }
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_stage_sync")
    public static void observersReceiveStagesAndTheRecoveryClear(GameTestHelper helper) {
        D4CLoveTrainMangaGameTests.withLinkedHuskVessel(helper, (user, vessel) -> {
            try (var observer = new D4CRecordingServerPlayer(helper, "mummy-stage-watcher", vessel.position())) {
                track(helper, observer, vessel);
                observer.clear();
                for (int threshold : D4CConfig.mummificationStageTicks()) {
                    setExposure(vessel, threshold - D4CLoveTrainManga.UPDATE_TICKS);
                    D4CLoveTrainManga.update(vessel);
                }
                D4CLoveTrainManga.update(vessel);
                helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), user),
                        "Setup: Love Train did not end");
                D4CLoveTrainManga.update(vessel);
                recoveryStep(vessel, 1200);
                List<Integer> stages = receivedStages(observer, vessel);
                helper.assertTrue(stages.equals(List.of(1, 2, 3, 4, 3, 0)),
                        "The tracking observer saw " + stages);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_late_sync")
    public static void lateObserversReceiveTheCurrentStage(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            recoveryStep(vessel, 8000);
            try (var observer = new D4CRecordingServerPlayer(helper, "mummy-late-watcher", vessel.position())) {
                track(helper, observer, vessel);
                helper.assertTrue(receivedStages(observer, vessel).equals(List.of(3)),
                        "The late observer saw " + receivedStages(observer, vessel));
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_death_sync")
    public static void deathClearsTheTrackedStage(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            try (var observer = new D4CRecordingServerPlayer(helper, "mummy-death-watcher", vessel.position())) {
                track(helper, observer, vessel);
                observer.clear();
                recoveryStep(vessel, 4200);
                vessel.kill();
                helper.assertTrue(receivedStages(observer, vessel).equals(List.of(2, 0)),
                        "The observer saw " + receivedStages(observer, vessel) + " when the creature died");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_player_sync")
    public static void thePlayerVesselAndItsObserverReceiveTheSameStage(GameTestHelper helper) {
        withHusk(helper, anchor -> {
            try (var vessel = new D4CRecordingServerPlayer(helper, "mummy-self", anchor.position());
                    var observer = new D4CRecordingServerPlayer(helper, "mummy-player-watcher", anchor.position())) {
                track(helper, observer, vessel.player);
                vessel.clear();
                observer.clear();
                recoveryStep(vessel.player, 4200);
                helper.assertTrue(receivedStages(vessel, vessel.player).equals(List.of(2))
                                && receivedStages(observer, vessel.player).equals(List.of(2)),
                        "The vessel saw " + receivedStages(vessel, vessel.player)
                                + " and the observer saw " + receivedStages(observer, vessel.player));
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_recovery_client_stage")
    public static void clientStageFollowsThePacketAndClears(GameTestHelper helper) {
        withHusk(helper, vessel -> {
            var incoming = new MummificationStagePayload(vessel.getId(), (byte) 4);
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                    helper.getLevel().registryAccess());
            try {
                MummificationStagePayload.STREAM_CODEC.encode(buffer, incoming);
                var decoded = MummificationStagePayload.STREAM_CODEC.decode(buffer);
                helper.assertTrue(incoming.equals(decoded) && !buffer.isReadable(), "The stage payload did not round-trip");
                helper.assertTrue(D4CMummificationClient.stage(vessel) == 0, "An entity began with a stale client stage");
                D4CMummificationClient.apply(vessel, decoded.stage());
                helper.assertTrue(D4CMummificationClient.stage(vessel) == 4, "The client never received stage IV");
                D4CMummificationClient.apply(vessel, 5);
                helper.assertTrue(D4CMummificationClient.stage(vessel) == 4, "An invalid stage overwrote the last stage");
                D4CMummificationClient.apply(vessel, 0);
                helper.assertTrue(D4CMummificationClient.stage(vessel) == 0, "The client kept a stale stage after clear");
            }
            finally {
                buffer.release();
            }
        });
    }

    private static void withHusk(GameTestHelper helper, Consumer<Husk> test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, () -> {
            Husk vessel = Objects.requireNonNull(EntityType.HUSK.create(helper.getLevel()));
            Vec3 position = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
            vessel.moveTo(position.x, position.y, position.z, 0, 0);
            vessel.setNoAi(true);
            vessel.setNoGravity(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(vessel), "Setup: creature did not spawn");
            try {
                test.accept(vessel);
                helper.succeed();
            }
            finally {
                vessel.discard();
            }
        });
    }

    private static void track(GameTestHelper helper, D4CRecordingServerPlayer observer, LivingEntity vessel) {
        var pos = vessel.chunkPosition();
        observer.player.setChunkTrackingView(ChunkTrackingView.of(pos, 2));
        observer.player.connection.chunkSender.dropChunk(observer.player, pos);
        var chunkSource = helper.getLevel().getChunkSource();
        chunkSource.move(observer.player);
        helper.assertTrue(chunkSource.chunkMap.getPlayersWatching(vessel).contains(observer.player),
                "Setup: mock observer was not paired with the entity by the server tracker");
        helper.assertTrue(observer.packets(ClientboundAddEntityPacket.class).stream()
                        .anyMatch(packet -> packet.getId() == vessel.getId()),
                "Setup: no spawn packet to the observer");
    }

    private static boolean receivedVanillaEffect(D4CRecordingServerPlayer player, LivingEntity vessel) {
        return player.packets(ClientboundUpdateMobEffectPacket.class).stream()
                .anyMatch(packet -> packet.getEntityId() == vessel.getId() && packet.getEffect().equals(D4CAddon.MUMMIFICATION));
    }

    private static List<Integer> receivedStages(D4CRecordingServerPlayer player, LivingEntity vessel) {
        return player.payloads(MummificationStagePayload.class).stream()
                .filter(packet -> packet.entityId() == vessel.getId())
                .mapToInt(MummificationStagePayload::stage).boxed().toList();
    }

    private static void assertRecovery(GameTestHelper helper, LivingEntity vessel, int start, double expected) {
        double actual = recoveryStep(vessel, start);
        helper.assertTrue(actual == expected, "Exposure " + start + " receded by " + actual + " instead of " + expected);
    }

    private static double recoveryStep(LivingEntity vessel, int start) {
        setExposure(vessel, start);
        D4CLoveTrainManga.update(vessel);
        return start - exposure(vessel);
    }

    private static void setExposure(LivingEntity vessel, int value) {
        vessel.getPersistentData().putInt(D4CLoveTrainManga.EXPOSURE, value);
    }

    private static double exposure(LivingEntity vessel) {
        return vessel.getPersistentData().getDouble(D4CLoveTrainManga.EXPOSURE);
    }

    @SuppressWarnings("unchecked")
    private static ModConfigSpec.ConfigValue<Object> recoverySetting(GameTestHelper helper) {
        Object setting = D4CConfig.SPEC.getValues().get("loveTrain." + RATES);
        helper.assertTrue(setting instanceof ModConfigSpec.ConfigValue<?>, "Missing recovery rate config");
        return (ModConfigSpec.ConfigValue<Object>) setting;
    }
}
