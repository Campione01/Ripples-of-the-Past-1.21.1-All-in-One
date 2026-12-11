package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.net.TwohOvertimePayload;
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
            TwohSoulEnergy.set(player, 16);
            player.advance(normalTicks - 1);
            helper.assertTrue(player.souls.equals(List.of(new SoulEnergyPayload(16, 16, 0, -1))) && player.overtime.isEmpty(),
                    "The ordinary stop advertised a drain");

            player.advance(1);
            player.expect(helper, 2, new SoulEnergyPayload(14, -2, 2, 100));
            player.expectOvertime(helper, 1, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true,
                    1, 2, 5, 5, false, 14, 0));
            player.advance(7);
            TwohSoulEnergy.add(player, 1);
            player.expect(helper, 3, new SoulEnergyPayload(15, 1, 2, 93));
            player.advance(12);
            helper.assertTrue(player.souls.size() == 3, "An extra packet appeared before the next paid second");
            player.advance(1);
            player.expect(helper, 4, new SoulEnergyPayload(13, -2, 2, 80));

            for (int i = 0; i < 3; i++) {
                player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
                player.expect(helper, 5 + i, new SoulEnergyPayload(10 - 3 * i, -3, 3, 60 - 20 * i));
            }
            player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
            player.expect(helper, 8, new SoulEnergyPayload(0, -4, 4, 100));
            player.expectOvertime(helper, 6, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true,
                    6, 4, 5, 5, false, 0, 0));
            helper.assertValueEqual(TwohSoulEnergy.get(player), 0L, "The doubled rate actually debited four souls");
            player.advance(TimeStopOvertimePolicy.EXTENSION_TICKS);
            player.expect(helper, 9, new SoulEnergyPayload(0, 0, 0, -1));
            player.expectOvertime(helper, 7, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, false,
                    6, 0, 5, 0, false, 0, 0));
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
            helper.assertTrue(abilityless.state.getInstance(abilityless.getId()).isEmpty() && abilityless.overtime.isEmpty(),
                    "An ability-less stop bought overtime despite having a full learned duration");
        }
        try (var player = new RecordingPlayer(helper); var respawned = new RecordingPlayer(helper)) {
            int duration = player.start(helper, false);
            helper.assertValueEqual(TwohOvertimePreferences.get(player), new TwohOvertimePreferences(true, true, false),
                    "Overtime preferences default to automatic purchases");
            TwohOvertimePreferences.update(player, false, false, true);
            respawned.copyAttachmentsFrom(player, true);
            helper.assertValueEqual(TwohOvertimePreferences.get(respawned), new TwohOvertimePreferences(false, false, true),
                    "Overtime preferences survived a death");
            TwohSoulEnergy.set(player, 100);
            player.advance(duration);
            helper.assertTrue(player.state.getInstance(player.getId()).isEmpty() && player.overtime.isEmpty(),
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
            player.expectOvertime(helper, 1, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true,
                    1, 0, 5, 5, true, 10, 0));
            player.advance(4 * TimeStopOvertimePolicy.EXTENSION_TICKS);
            player.expectOvertime(helper, 5, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true,
                    5, 0, 5, 1, true, 9, 0));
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
            player.expect(helper, 2, new SoulEnergyPayload(3, -2, 2, 100));
            var active = player.state.suspensionSnapshot(player, player.ability);
            helper.assertTrue(active != null && active.phase() == Phase.ACTIVE, "Native suspension opener: " + active);
            int remaining = active.activeDurationTicksRemaining();
            int manualTicks = TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS;
            helper.assertTrue(remaining > manualTicks && remaining < TimeStopOvertimePolicy.EXTENSION_TICKS,
                    "Expected enough of the prepaid segment for the manual resume countdown");
            helper.assertTrue(player.state.handleSuspensionInput(player, player.ability, Action.TEMP_CANCEL),
                    "The test could not temporarily cancel the prepaid segment");
            player.expect(helper, 3, new SoulEnergyPayload(3, 0, 0, -1));
            player.expectOvertime(helper, 2, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, false,
                    1, 0, 5, 0, false, 3, 0));
            helper.assertTrue(player.state.handleSuspensionInput(player, player.ability, Action.SWIFT),
                    "The test could not resume the prepaid segment");
            player.expect(helper, 4, new SoulEnergyPayload(3, 0, 2, 80 + remaining));
            player.expectOvertime(helper, 3, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true,
                    1, 2, 5, 5, false, 3, 0));
            helper.assertTrue(player.state.requestManualResume(player.getId()), "Manual resume was refused");
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(player.state.getInstance(player.getId()).filter(TimeStopState.Instance::ticksManuallySet)
                        .isPresent(), "Manual resume must still be counting down before expiry");
                player.expect(helper, 5, new SoulEnergyPayload(3, 0, 0, -1));
                player.expectOvertime(helper, 4, new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, false,
                        1, 0, 5, 0, false, 3, 0));
                TwohSoulEnergy.add(player, 1);
                player.expect(helper, 6, new SoulEnergyPayload(4, 1, 0, -1));
            });
            helper.runAfterDelay(manualTicks + 1, () -> {
                helper.assertTrue(player.state.getInstance(player.getId()).isEmpty(), "Manual resume bought another second");
                player.expect(helper, 6, new SoulEnergyPayload(4, 1, 0, -1));
                helper.succeed();
            });
        });
    }

    private static final class RecordingPlayer extends FakePlayer implements AutoCloseable, GameTestListener {
        private final TimeStopState state;
        private final EmbeddedChannel channel;
        private final List<SoulEnergyPayload> souls = new ArrayList<>();
        private final List<TwohOvertimePayload> overtime = new ArrayList<>();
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
                    if (packet instanceof ClientboundCustomPayloadPacket custom) {
                        if (custom.payload() instanceof SoulEnergyPayload soul) {
                            souls.add(soul);
                        }
                        else if (custom.payload() instanceof TwohOvertimePayload overtimeState) {
                            overtime.add(overtimeState);
                        }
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

        private void expectOvertime(GameTestHelper helper, int count, TwohOvertimePayload packet) {
            helper.assertValueEqual(overtime.size(), count, "Overtime packet count");
            helper.assertValueEqual(overtime.getLast(), packet, "Overtime packet contents");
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
