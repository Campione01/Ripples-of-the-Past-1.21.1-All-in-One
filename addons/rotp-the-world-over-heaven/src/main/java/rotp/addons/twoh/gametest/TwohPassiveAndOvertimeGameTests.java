package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.core.JojoModConfig;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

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
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPassiveAndOvertimeGameTests {
    private TwohPassiveAndOvertimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_overtime")
    public static void overtimePaymentsDrawActualSoulBalance(GameTestHelper helper) {
        try (var player = new RecordingPlayer(helper)) {
            int normalTicks = player.start(helper, false);
            TwohSoulEnergy.set(player, 13);
            player.advance(normalTicks - 1);
            player.expect(helper, 1, new SoulEnergyPayload(13, 13));
            helper.assertTrue(TwohTimeStop.runningProcessId(player) == -1, "The ordinary stop counts as paid overtime");

            player.advance(1);
            player.expect(helper, 2, new SoulEnergyPayload(11, -2));
            helper.assertValueEqual(TwohTimeStop.costPerSecond(player), 2L, "What the first second of overtime took");
            player.advance(7);
            TwohSoulEnergy.add(player, 1);
            player.expect(helper, 3, new SoulEnergyPayload(12, 1));
            player.advance(12);
            helper.assertTrue(player.souls.size() == 3, "An extra packet appeared before the next paid second");
            player.advance(1);
            player.expect(helper, 4, new SoulEnergyPayload(10, -2));

            for (int i = 0; i < 3; i++) {
                player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
                player.expect(helper, 5 + i, new SoulEnergyPayload(8 - 2 * i, -2));
            }
            player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
            player.expect(helper, 8, new SoulEnergyPayload(0, -4));
            helper.assertTrue(TwohTimeStop.costPerSecond(player) == 4 && TwohTimeStop.processElapsedSeconds(player) == 5,
                    "The first price step does not take four souls after five seconds");
            player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
            player.expect(helper, 8, new SoulEnergyPayload(0, -4));
            helper.assertTrue(TwohTimeStop.runningProcessId(player) == -1 && TwohTimeStop.costPerSecond(player) == 0,
                    "The overtime outlived the second he could not pay for");
            helper.assertTrue(player.state.getInstance(player.getId()).isEmpty(), "An unaffordable second extended time stop");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overtime")
    public static void o23OvertimeCapsAndTrainsOnlyTheOrdinaryStop(GameTestHelper helper) {
        int previousCap = TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.get();
        try (var player = new RecordingPlayer(helper)) {
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(2);
            int duration = player.start(helper, false, TimeStopLearning.TIME_STOP, 1.0F);
            var power = PowerClass.STAND.get(player);
            var progress = power.getCurTypeData();
            float trainedBefore = progress.getAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP);
            TwohSoulEnergy.set(player, 100);
            player.advance(duration);
            float staminaAfterBase = power.getStamina();
            player.advance(2 * TimeStopOvertimePolicy.EXTENSION_TICKS);
            helper.assertTrue(player.state.getInstance(player.getId()).isEmpty(), "The third second passed the configured cap");
            helper.assertValueEqual(TwohSoulEnergy.get(player), 96L, "Only two seconds were paid");
            helper.assertValueEqual(power.getStamina(), staminaAfterBase, "Paid overtime consumed stamina");
            helper.assertValueEqual(progress.getAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP),
                    trainedBefore + duration * TwohTuning.TIME_STOP_LEARNING, "Paid overtime trained the ordinary stop");
        }
        finally {
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(previousCap);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overtime")
    public static void o23OnlyTheTimeStopAbilityCanExtendAndPrefsCopyOnDeath(GameTestHelper helper) {
        try (var abilityless = new RecordingPlayer(helper)) {
            int duration = abilityless.start(helper, false, null, 0.0F);
            TwohSoulEnergy.set(abilityless, 100);
            abilityless.advance(duration);
            helper.assertTrue(abilityless.state.getInstance(abilityless.getId()).isEmpty()
                            && TwohSoulEnergy.get(abilityless) == 100,
                    "An ability-less stop bought overtime despite having a full learned duration");
        }
        try (var player = new RecordingPlayer(helper); var respawned = new RecordingPlayer(helper)) {
            int duration = player.start(helper, false);
            helper.assertValueEqual(TwohOvertimePreferences.get(player), new TwohOvertimePreferences(true, true),
                    "Overtime preferences default to automatic purchases");
            TwohOvertimePreferences.update(player, false, false);
            respawned.copyAttachmentsFrom(player, true);
            helper.assertValueEqual(TwohOvertimePreferences.get(respawned), new TwohOvertimePreferences(false, false),
                    "Overtime preferences survived a death");
            TwohSoulEnergy.set(player, 100);
            player.advance(duration);
            helper.assertTrue(player.state.getInstance(player.getId()).isEmpty(),
                    "Turning off auto overtime still bought an extension");
            helper.assertValueEqual(TwohSoulEnergy.get(player), 100L, "Refusing overtime spent souls");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overtime")
    public static void o23RealmDiscountCarriesAcrossBoughtSeconds(GameTestHelper helper) {
        var previous = TwohTimeStop.ownRealmSessionCheck();
        try (var player = new RecordingPlayer(helper)) {
            TwohTimeStop.setOwnRealmSessionCheck(owner -> owner == player);
            int duration = player.start(helper, false);
            TwohSoulEnergy.set(player, 10);
            player.advance(duration);
            helper.assertTrue(TwohTimeStop.runningProcessId(player) >= 0 && TwohTimeStop.costPerSecond(player) == 0
                    && TwohSoulEnergy.get(player) == 10, "The first second in his own Heaven took a whole soul");
            player.advance(4 * TimeStopOvertimePolicy.EXTENSION_TICKS);
            helper.assertTrue(TwohTimeStop.costPerSecond(player) == 1 && TwohTimeStop.processElapsedSeconds(player) == 4,
                    "The fifth second does not take the soul the four before it carried");
            helper.assertValueEqual(TwohSoulEnergy.get(player), 9L, "The discounted fractions added to one paid soul");
        }
        finally {
            TwohTimeStop.setOwnRealmSessionCheck(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 165, batch = "twoh_overtime_suspension")
    public static void overtimeDrainClearsOnSuspendAndManualResume(GameTestHelper helper) {
        var player = new RecordingPlayer(helper);
        helper.testInfo.addListener(player);
        int normalTicks = player.start(helper, true);
        TwohSoulEnergy.set(player, 5);
        helper.runAfterDelay(normalTicks + 7, () -> {
            player.expect(helper, 2, new SoulEnergyPayload(3, -2));
            var active = player.state.suspensionSnapshot(player, player.ability);
            helper.assertTrue(active != null && active.phase() == Phase.ACTIVE, "Native suspension opener: " + active);
            int remaining = active.activeDurationTicksRemaining();
            int manualTicks = TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS;
            helper.assertTrue(remaining > manualTicks && remaining < TimeStopOvertimePolicy.EXTENSION_TICKS,
                    "Expected enough of the prepaid segment for the manual resume countdown");
            helper.assertTrue(player.state.handleSuspensionInput(player, player.ability, Action.TEMP_CANCEL),
                    "The test could not temporarily cancel the prepaid segment");
            helper.assertTrue(TwohTimeStop.runningProcessId(player) == -1, "A suspended stop counts as running overtime");
            helper.assertTrue(player.state.handleSuspensionInput(player, player.ability, Action.SWIFT),
                    "The test could not resume the prepaid segment");
            helper.assertTrue(TwohTimeStop.runningProcessId(player) >= 0 && TwohTimeStop.costPerSecond(player) == 2,
                    "The resumed segment lost the second he had paid for");
            player.expect(helper, 2, new SoulEnergyPayload(3, -2));
            helper.assertTrue(player.state.requestManualResume(player.getId()), "Manual resume was refused");
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(player.state.getInstance(player.getId()).filter(TimeStopState.Instance::ticksManuallySet)
                        .isPresent(), "Manual resume must still be counting down before expiry");
                helper.assertTrue(TwohTimeStop.runningProcessId(player) == -1, "The overtime outlived the manual resume");
                TwohSoulEnergy.add(player, 1);
                player.expect(helper, 3, new SoulEnergyPayload(4, 1));
            });
            helper.runAfterDelay(manualTicks + 1, () -> {
                helper.assertTrue(player.state.getInstance(player.getId()).isEmpty(), "Manual resume bought another second");
                player.expect(helper, 3, new SoulEnergyPayload(4, 1));
                helper.succeed();
            });
        });
    }

    private static final class RecordingPlayer extends FakePlayer implements AutoCloseable, GameTestListener {
        private final TimeStopState state;
        private final EmbeddedChannel channel;
        private final List<SoulEnergyPayload> souls = new ArrayList<>();
        private TimeStopAbility ability;

        private RecordingPlayer(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohOvertimeTest"));
            state = serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
            setPos(helper.absolutePos(new BlockPos(2, 3, 2)).getCenter());
            setNoGravity(true);
            noPhysics = true;
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(serverLevel().getServer(), transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof SoulEnergyPayload soul) {
                        souls.add(soul);
                    }
                }
            };
        }

        private int start(GameTestHelper helper, boolean suspensible) {
            return start(helper, suspensible, TimeStopLearning.TIME_STOP, 0.0F);
        }

        private int start(GameTestHelper helper, boolean suspensible, String starterName, float staminaPerTick) {
            helper.assertTrue(serverLevel().addFreshEntity(this), "Could not track the time-stop owner");
            var power = PowerClass.STAND.attachGet(this);
            power.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            power.setStamina(power.getMaxStamina());
            ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
            int duration = TimeStopLearning.getTimeStopTicks(power);
            if (suspensible) {
                int opener = JojoModConfig.getCommonConfigInstance(false).timeStopSuspensionSettings().openerTicks();
                duration = Math.max(duration, opener);
                addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, duration, 0, false, false, true));
            }
            var instance = TimeStopState.Instance.of(getId(), duration, duration, chunkPosition(), 1, this,
                    "the_world_time_stop").withStaminaCostTick(staminaPerTick);
            var starter = starterName != null ? power.getAbility(starterName) : null;
            helper.assertTrue(ability != null && ability.isAbilityUnlocked(power)
                    && state.commitPreStart(ModEventHooks.onTimeStopPreStart(serverLevel(), instance), starter,
                            0, 0, suspensible ? this : null), "The ordinary time stop was refused");
            return duration;
        }

        private void advance(int ticks) {
            for (int i = 0; i < ticks; i++) {
                state.tickLifecycle();
            }
        }

        private void expect(GameTestHelper helper, int count, SoulEnergyPayload packet) {
            helper.assertValueEqual(souls.size(), count, "Soul packet count");
            helper.assertValueEqual(souls.getLast(), packet, "Soul packet contents");
        }

        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            close();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
            close();
        }

        @Override
        public void close() {
            state.endSuspension(this);
            state.removeInstance(getId());
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
