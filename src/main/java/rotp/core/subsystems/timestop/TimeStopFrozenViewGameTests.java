package rotp.core.subsystems.timestop;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopFrozenViewGameTests {
    private TimeStopFrozenViewGameTests() {}

    @GameTest(template = "empty")
    public static void freezesOnlyAnUnawareViewerWhenTheServerEnablesTheStillFrame(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        FakePlayer viewer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FrozenViewPlayer"));
        try {
            helper.assertFalse(allowView.getDefault(), "The default must freeze the view of an unaware player");
            allowView.set(false);
            helper.assertTrue(TimeStopFrozenView.shouldFreeze(viewer, false, false),
                    "An ordinary frozen player must receive the still-frame instruction");
            helper.assertFalse(TimeStopFrozenView.shouldFreeze(viewer, true, false),
                    "An existing sight-only player must keep their view");
            helper.assertFalse(TimeStopFrozenView.shouldFreeze(viewer, true, true),
                    "An existing movement exemption must keep its view");
            for (String standId : List.of("geraddon:ger_stand", "rotp_mih:made_in_heaven",
                    "rotp_cm:cmoon", "cmoon_rm:cmoon", "jumping_jack_flash:jumping_jack_flash")) {
                helper.assertTrue(TimeStopFrozenView.isViewOnlyStand(ResourceLocation.parse(standId)),
                        "Missing view-only exemption for " + standId);
            }
            helper.assertFalse(TimeStopFrozenView.isViewOnlyStand(ResourceLocation.parse("rotp_echoes:echoes_act3")),
                    "Echoes ACT3 must not get a gravity Stand exemption");
            allowView.set(true);
            helper.assertFalse(TimeStopFrozenView.shouldFreeze(viewer, false, false),
                    "The server's view toggle must suppress the still-frame instruction");
        }
        finally {
            allowView.set(previous);
            viewer.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void viewerPacketAndCaptureEdgesPreserveLegacyAwareness(GameTestHelper helper) {
        TrTimeStopPlayerStatePacket frozen = new TrTimeStopPlayerStatePacket(false, false, true, Level.NETHER);
        TrTimeStopPlayerStatePacket stillUnableToSee = new TrTimeStopPlayerStatePacket(false, false, false, Level.NETHER);
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.encode(wire, frozen);
            TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.encode(wire, stillUnableToSee);
            helper.assertTrue(frozen.equals(TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.decode(wire)),
                    "The packet lost its target level, awareness or still-frame flag");
            helper.assertTrue(stillUnableToSee.equals(TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.decode(wire))
                            && !wire.isReadable(),
                    "Clearing the view must preserve legacy awareness and fully decode the packet");

            TimeStopClientAwareness.reset();
            TimeStopClientAwareness.apply(frozen.canSee(), frozen.canMove(), frozen.frozenView());
            long firstCapture = TimeStopClientAwareness.frozenViewCaptureToken();
            helper.assertTrue(firstCapture > 0 && TimeStopClientAwareness.isFrozenView()
                            && !TimeStopClientAwareness.canMove() && !TimeStopClientAwareness.canSee(),
                    "The first freeze must request capture without affecting capabilities");
            TimeStopClientAwareness.apply(frozen.canSee(), frozen.canMove(), frozen.frozenView());
            TimeStopClientAwareness.apply(frozen.canSee(), frozen.canMove());
            helper.assertTrue(TimeStopClientAwareness.frozenViewCaptureToken() == firstCapture,
                    "A repeated state or movement-only update must not replace the captured frame");
            TimeStopClientAwareness.apply(false, false, false);
            helper.assertTrue(TimeStopClientAwareness.frozenViewCaptureToken() == 0
                            && TimeStopClientAwareness.isVisionRestricted(),
                    "A frame release must preserve the existing vision restriction");
            TimeStopClientAwareness.apply(false, false, true);
            helper.assertTrue(TimeStopClientAwareness.frozenViewCaptureToken() > firstCapture,
                    "A second freeze must request a new capture");
            TimeStopClientAwareness.reset();
            helper.assertTrue(TimeStopClientAwareness.frozenViewCaptureToken() == 0
                            && TimeStopClientAwareness.canMove() && TimeStopClientAwareness.canSee(),
                    "Reset must clear the frame and restore default capabilities");
        }
        finally {
            wire.release();
            TimeStopClientAwareness.reset();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void suspensionConfigConvertsSecondsAndUsesTheShorterList(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        ModConfigSpec.ConfigValue<Integer> max = config("Time Stop", "suspension", "maxSuspensions");
        ModConfigSpec.ConfigValue<Integer> opener = config("Time Stop", "suspension", "tempCancelOpenerTicks");
        ModConfigSpec.ConfigValue<List<? extends Number>> hold = config("Time Stop", "suspension", "holdWindowSeconds");
        ModConfigSpec.ConfigValue<List<? extends Number>> extra = config("Time Stop", "suspension", "extraCooldownSeconds");
        boolean previousAllowView = allowView.get();
        int previousMax = max.get();
        int previousOpener = opener.get();
        List<? extends Number> previousHold = hold.get();
        List<? extends Number> previousExtra = extra.get();
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            JojoModConfig.resetSyncedConfig();
            JojoModConfig.Common client = JojoModConfig.getCommonConfigInstance(true);
            helper.assertTrue(client.timeStopSuspensionSettings().equals(
                            new TemporalSuspension.Settings(2, 35, List.of(100, 60), List.of(30, 30))),
                    "The Time Stop suspension defaults changed");
            allowView.set(true);
            max.set(4);
            opener.set(13);
            hold.set(List.of(7, 0.01D, 6.0D));
            extra.set(List.of(2.25D, 0.0D));
            JojoModConfig.Common server = JojoModConfig.getCommonConfigInstance(false);
            TemporalSuspension.Settings expected = new TemporalSuspension.Settings(2, 13, List.of(140, 1), List.of(45, 0));
            helper.assertTrue(server.timeStopSuspensionSettings().equals(expected),
                    "The shorter list must cap enabled suspensions and round windows to at least one tick");
            new JojoModConfig.Common.SyncedValues(server).writeToBuf(wire);
            JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(wire));
            helper.assertTrue(client.timeStopSuspensionSettings().equals(expected)
                            && client.frozenPlayersCanSee.get() && !wire.isReadable(),
                    "The client must receive the common configuration without losing timed entries");
            hold.set(List.of());
            helper.assertTrue(server.timeStopSuspensionSettings().maxSuspensions() == 0,
                    "A list with zero entries disables suspension");
        }
        finally {
            wire.release();
            allowView.set(previousAllowView);
            max.set(previousMax);
            opener.set(previousOpener);
            hold.set(previousHold);
            extra.set(previousExtra);
            JojoModConfig.resetSyncedConfig();
        }
        helper.succeed();
    }

    private static <T> ModConfigSpec.ConfigValue<T> config(String... path) {
        List<String> fullPath = new ArrayList<>(List.of("Stand settings"));
        fullPath.addAll(List.of(path));
        return JojoModConfig.COMMON_SPEC.getValues().get(fullPath);
    }
}
