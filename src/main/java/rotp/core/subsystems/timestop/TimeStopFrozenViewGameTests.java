package rotp.core.subsystems.timestop;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.api.timestop.TimeStopViewProviders;
import rotp.core.core.JojoMod;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopFrozenViewGameTests {
    private static final String TIME_STOP_VIEW_BATCH = "jojo_ripples_time_stop_view";
    private static final ResourceLocation CONDITIONAL_FIXTURE = JojoMod.resLoc("d04_conditional_view_fixture");
    private static final String HIGHEST_FORM = "d04_highest_form";
    private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
            PowerSkillUnlocks.register(JojoMod.resLoc("d04_time_stop_view_gametest"));

    static {
        TimeStopViewProviders.register(CONDITIONAL_FIXTURE, player -> player.getTags().contains(HIGHEST_FORM));
    }

    private TimeStopFrozenViewGameTests() {}

    @GameTest(template = "empty", batch = TIME_STOP_VIEW_BATCH)
    public static void freezesOnlyAnUnawareViewerWhenTheServerEnablesTheStillFrame(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        FakePlayer viewer = viewer(helper);
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            helper.assertFalse(allowView.getDefault(), "The default must freeze the view of an unaware player");
            allowView.set(false);
            helper.assertFalse(state.shouldFreezePlayerView(viewer), "The still requires an active covering stop");
            var stopped = GameTestTimeStops.hold(helper, new ChunkPos(viewer.blockPosition()), 1, 40);
            StandPower power = PowerClass.STAND.attachGet(viewer);
            power.setStand(ModStands.MAGICIANS_RED.get());
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(state.shouldFreezePlayerView(viewer), "An ordinary Stand at max Resolve still needs the frame");
            for (String standId : List.of("rotp_mih:made_in_heaven", "rotp_cm:cmoon", "cmoon_rm:cmoon")) {
                grantFixtureStand(power, ResourceLocation.parse(standId));
                power.setResolveLevel(0);
                helper.assertFalse(state.shouldFreezePlayerView(viewer), "The always-visible Stand lost sight: " + standId);
                helper.assertFalse(state.canPlayerSeeAndMove(viewer).canMove(), "A sight grant changed movement: " + standId);
            }
            grantFixtureStand(power, ResourceLocation.parse("geraddon:ger_stand"));
            power.setResolveLevel(0);
            helper.assertTrue(state.shouldFreezePlayerView(viewer),
                    "The GER user's own sight in stopped time is gone: its Stand is no longer an always-visible one");
            power.setStand(ModStands.THE_WORLD.get());
            power.setResolveLevel(0);
            helper.assertFalse(power.getAbility("time_stop").isAbilityUnlocked(power),
                    "Fixture needs The World's Time Stop to start locked");
            helper.assertTrue(state.shouldFreezePlayerView(viewer), "Owning a Time Stop Stand does not unlock its view");
            power.setResolveLevel(2);
            TEST_UNLOCKS.forceUnlock(power, "time_stop");
            helper.assertTrue(power.getResolveLevel() < power.getMaxResolveLevel()
                            && power.getAbility("time_stop").isAbilityUnlocked(power),
                    "Fixture needs an unlocked Time Stop below max Resolve");
            helper.assertFalse(state.shouldFreezePlayerView(viewer), "Unlocked Time Stop must see before max Resolve");
            power.setStand(ModStands.MAGICIANS_RED.get());
            allowView.set(true);
            helper.assertFalse(state.shouldFreezePlayerView(viewer),
                    "The server's view toggle must suppress the still-frame instruction");
            stopped.release();
        }
        finally {
            allowView.set(previous);
            viewer.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = TIME_STOP_VIEW_BATCH)
    public static void highestFormAndMaxResolveControlCaptureWithoutChangingMovement(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        FakePlayer viewer = viewer(helper);
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            allowView.set(false);
            var stopped = GameTestTimeStops.hold(helper, new ChunkPos(viewer.blockPosition()), 1, 40);
            StandPower power = PowerClass.STAND.attachGet(viewer);
            grantFixtureStand(power, CONDITIONAL_FIXTURE);
            // A mover must still get the frame when their independent sight gate is closed.
            viewer.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 40));
            TimeStopClientAwareness.reset();
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(stopped.isActive() && state.isTimeStopped(viewer),
                    "Fixture viewer must remain covered when it can move");
            long lowerForm = captureToken(helper, state, viewer);
            helper.assertTrue(lowerForm > 0, "Maximum Resolve alone must not bypass the highest-form gate"
                    + " (provider=" + TimeStopViewProviders.canSee(viewer)
                    + ", frozenView=" + state.shouldFreezePlayerView(viewer) + ")");
            viewer.addTag(HIGHEST_FORM);
            power.setResolveLevel(power.getMaxResolveLevel() - 1);
            helper.assertTrue(captureToken(helper, state, viewer) == lowerForm,
                    "Highest form below max Resolve must keep the same capture");
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(captureToken(helper, state, viewer) == 0,
                    "Highest form at max Resolve must release the capture");
            viewer.removeTag(HIGHEST_FORM);
            helper.assertTrue(captureToken(helper, state, viewer) > lowerForm,
                    "Losing the form must request a fresh capture");
            stopped.release();
            helper.assertTrue(captureToken(helper, state, viewer) == 0, "Ending the stop must release the capture");
        }
        finally {
            allowView.set(previous);
            viewer.discard();
            TimeStopClientAwareness.reset();
        }
        helper.succeed();
    }

    // A creative or spectating player is not stopped by time stop (CORE-QUESTIONS, behaviour 9), but the server sent such a player
    // the still frame of a viewer who cannot see: it flew about in a grey picture that did not change. The survival viewer is the
    // control, and the awareness it is sent is what the client acts on.
    @GameTest(template = "empty", batch = TIME_STOP_VIEW_BATCH)
    public static void aCreativeOrSpectatingViewerIsGivenNoStillFrameByAnOrdinaryStop(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        RecordingViewer viewer = recordingViewer(helper);
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            allowView.set(false);
            var stopped = GameTestTimeStops.hold(helper, new ChunkPos(viewer.blockPosition()), 1, 40);
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE, GameType.SPECTATOR)) {
                boolean stillFrame = mode == GameType.SURVIVAL;
                viewer.setGameMode(mode);
                helper.assertTrue(state.isTimeStopped(viewer), "The viewer must be inside the stop as " + mode);
                TrTimeStopPlayerStatePacket sent = awarenessSent(helper, state, viewer);
                helper.assertTrue(state.shouldFreezePlayerView(viewer) == stillFrame && sent.frozenView() == stillFrame,
                        "A viewer as " + mode + (stillFrame ? " must" : " must not") + " be given the still frame: " + sent);
                helper.assertTrue(sent.canSee() == !stillFrame && sent.canMove() == !stillFrame,
                        "The sight or movement of a viewer as " + mode + " is not the one of that game mode: " + sent);
            }
            stopped.release();
        }
        finally {
            allowView.set(previous);
            state.sendPlayerAwarenessRestore(viewer);
            viewer.discard();
            viewer.channel.finishAndReleaseAll();
        }
        helper.succeed();
    }

    // The player who owns an integrated server (a single-player world, the host of a LAN one) moves and sees in an ordinary stop, as in
    // 1.16 (canPlayerMoveInStoppedTime): the stop does not hold him, and the grey still is for the players it holds. An absolute stop binds
    // him like anyone, view and movement. Another survival player is the control; the game test server has no owner, so the test names one.
    @GameTest(template = "empty", batch = TIME_STOP_VIEW_BATCH)
    public static void theOwnerOfTheServerIsGivenNoStillFrameByAnOrdinaryStopAndIsHeldByAnAbsoluteOneLikeAnyone(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        RecordingViewer viewer = recordingViewer(helper);
        // An absolute stop ends only with its owner; this one never joins the level, so nobody is bound to it
        ArmorStand stopper = new ArmorStand(helper.getLevel(), viewer.getX(), viewer.getY(), viewer.getZ());
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        AtomicBoolean owns = new AtomicBoolean();
        Runnable restoreOwner = TimeStopState.overrideServerOwnerForGameTest(player -> player == viewer && owns.get());
        try {
            allowView.set(false);
            var ordinary = GameTestTimeStops.hold(helper, new ChunkPos(viewer.blockPosition()), 1, 40);
            helper.assertTrue(state.isTimeStopped(viewer), "The viewer must be inside the stop");
            for (boolean owner : List.of(false, true)) {
                owns.set(owner);
                TrTimeStopPlayerStatePacket sent = awarenessSent(helper, state, viewer);
                helper.assertTrue(state.shouldFreezePlayerView(viewer) == !owner && sent.frozenView() == !owner,
                        "A survival player who " + (owner ? "owns the server must not" : "does not own it must")
                                + " be given the still frame of an ordinary stop: " + sent);
                helper.assertTrue(sent.canSee() == owner && sent.canMove() == owner,
                        "The sight or movement of a survival player who " + (owner ? "owns the server" : "does not own it")
                                + " in an ordinary stop is not the one the rule gives: " + sent);
            }
            ordinary.release();
            var absolute = new TimeStopState.Instance(stopper.getId(), 40, 40, new ChunkPos(viewer.blockPosition()), 1, stopper.getId(),
                    "jojo_ripples_game_test_absolute_stop").withAbsolute(true);
            helper.assertTrue(state.tryPutInstance(absolute), "Fixture: the absolute stop was not admitted");
            for (boolean owner : List.of(false, true)) {
                owns.set(owner);
                TrTimeStopPlayerStatePacket sent = awarenessSent(helper, state, viewer);
                helper.assertTrue(state.shouldFreezePlayerView(viewer) && sent.frozenView() && !sent.canMove(),
                        "A survival player who " + (owner ? "owns the server" : "does not own it")
                                + " must be held by an absolute stop, view and movement: " + sent);
            }
        }
        finally {
            restoreOwner.run();
            allowView.set(previous);
            state.endAbsoluteStopForDepartingOwner(stopper);
            state.sendPlayerAwarenessRestore(viewer);
            viewer.discard();
            viewer.channel.finishAndReleaseAll();
        }
        helper.assertTrue(state.getInstance(stopper.getId()).isEmpty(),
                "Fixture: the absolute stop outlives its test, and the tests that run after it in this tick meet it");
        helper.succeed();
    }

    // What a possessing player is for time stop is the game mode he had before the possession: a survival player who possesses is
    // still stopped, a creative one is not, as for his movement. His view while he possesses is not changed by this.
    @GameTest(template = "empty", batch = TIME_STOP_VIEW_BATCH)
    public static void aPossessingViewerIsGivenTheStillFrameOfTheGameModeItHadBeforeThePossession(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> allowView = config("Time Stop", "frozenPlayersCanSee");
        boolean previous = allowView.get();
        RecordingViewer viewer = recordingViewer(helper);
        helper.assertTrue(helper.getLevel().addFreshEntity(viewer), "Fixture could not add the viewer");
        Pig host = helper.spawn(EntityType.PIG, new Vec3(0.5D, 2.0D, 0.5D));
        host.setNoAi(true);
        TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        try {
            allowView.set(false);
            var stopped = GameTestTimeStops.hold(helper, new ChunkPos(viewer.blockPosition()), 1, 40);
            for (GameType before : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                boolean stillFrame = before == GameType.SURVIVAL;
                viewer.setGameMode(before);
                LivingComponentPossession.setPossessionTarget(viewer, host, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
                helper.assertTrue(viewer.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                                && LivingComponentPossession.getActualGameModeWhilePossessing(viewer).orElse(null) == before,
                        "Fixture: the possession must be a spectator who had been " + before);
                helper.assertTrue(state.isTimeStopped(viewer), "The possessing viewer must stay inside the stop, from " + before);
                TrTimeStopPlayerStatePacket sent = awarenessSent(helper, state, viewer);
                helper.assertTrue(state.shouldFreezePlayerView(viewer) == stillFrame && sent.frozenView() == stillFrame,
                        "A viewer who possesses, from " + before + (stillFrame ? ", must" : ", must not")
                                + " be given the still frame: " + sent);
                LivingComponentPossession.setPossessionTarget(viewer, null, null);
                helper.assertTrue(viewer.gameMode.getGameModeForPlayer() == before,
                        "Fixture: the possession did not give back " + before);
            }
            stopped.release();
        }
        finally {
            allowView.set(previous);
            LivingComponentPossession.setPossessionTarget(viewer, null, null);
            state.sendPlayerAwarenessRestore(viewer);
            viewer.discard();
            viewer.channel.finishAndReleaseAll();
            host.discard();
        }
        helper.succeed();
    }

    private static RecordingViewer recordingViewer(GameTestHelper helper) {
        RecordingViewer player = new RecordingViewer(helper.getLevel());
        BlockPos pos = helper.absolutePos(new BlockPos(0, 2, 0));
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        return player;
    }

    private static TrTimeStopPlayerStatePacket awarenessSent(GameTestHelper helper, TimeStopState state, RecordingViewer viewer) {
        viewer.awareness.clear();
        state.sendPlayerAwareness(viewer);
        helper.assertTrue(!viewer.awareness.isEmpty(), "The server sent the viewer no awareness");
        return viewer.awareness.getLast();
    }

    private static final class RecordingViewer extends FakePlayer {
        private final EmbeddedChannel channel;
        private final List<TrTimeStopPlayerStatePacket> awareness = new ArrayList<>();

        private RecordingViewer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "FrozenViewRecorder"));
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(level.getServer(), transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    record(packet);
                }
            };
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::record);
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof TrTimeStopPlayerStatePacket state) {
                awareness.add(state);
            }
        }
    }

    private static FakePlayer viewer(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FrozenViewPlayer"));
        BlockPos pos = helper.absolutePos(new BlockPos(0, 2, 0));
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        return player;
    }

    private static void grantFixtureStand(StandPower power, ResourceLocation id) {
        power.setStand(new NoSummonStandType(null, new MovesetBuilder(), id));
    }

    private static long captureToken(GameTestHelper helper, TimeStopState state, FakePlayer viewer) {
        var movement = state.canPlayerSeeAndMove(viewer);
        var packet = new TrTimeStopPlayerStatePacket(movement.canSee(), movement.canMove(),
                state.shouldFreezePlayerView(viewer), viewer.level().dimension());
        TimeStopClientAwareness.apply(packet.canSee(), packet.canMove(), packet.frozenView());
        helper.assertTrue(movement.canMove() && TimeStopClientAwareness.canMove(),
                "The revised sight gate must leave existing movement permissions intact");
        return TimeStopClientAwareness.frozenViewCaptureToken();
    }

    @GameTest(template = "empty")
    public static void viewerPacketAndCaptureEdgesPreserveLegacyAwareness(GameTestHelper helper) {
        TrTimeStopPlayerStatePacket frozen = new TrTimeStopPlayerStatePacket(false, false, true, Level.NETHER);
        TrTimeStopPlayerStatePacket stillUnableToSee = new TrTimeStopPlayerStatePacket(false, false, false, Level.NETHER);
        TrTimeStopPlayerStatePacket movingWithStill = new TrTimeStopPlayerStatePacket(true, true, true, Level.NETHER);
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.encode(wire, frozen);
            TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.encode(wire, stillUnableToSee);
            TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.encode(wire, movingWithStill);
            helper.assertTrue(frozen.equals(TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.decode(wire)),
                    "The packet lost its target level, awareness or still-frame flag");
            helper.assertTrue(stillUnableToSee.equals(TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.decode(wire)),
                    "Clearing the view must preserve legacy awareness");
            var moved = TrTimeStopPlayerStatePacket.Handler.STREAM_CODEC.decode(wire);
            helper.assertTrue(moved.equals(movingWithStill) && moved.canMove() && moved.frozenView() && !wire.isReadable(),
                    "The wire must carry the independent still and movement flags together");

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
