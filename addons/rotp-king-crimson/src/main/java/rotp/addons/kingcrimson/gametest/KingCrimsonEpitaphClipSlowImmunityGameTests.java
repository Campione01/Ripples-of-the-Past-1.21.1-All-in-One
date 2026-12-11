package rotp.addons.kingcrimson.gametest;

import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.UnconfiguredPipelineHandler;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig.EpitaphForm;
import rotp.addons.kingcrimson.KingCrimsonConfig.TestOverrides;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipSlowdown;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Entry;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Question;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphClipSlowImmunityGameTests {
    private static final int SESSION = 811;
    private static final Predicate<Entity> NO_EXEMPTION = entity -> false;
    private static Predicate<Entity> slowExemption = NO_EXEMPTION;
    private static boolean ruleRegistered;

    private KingCrimsonEpitaphClipSlowImmunityGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_epitaph_slow_immune_player")
    public static void immunePlayerInAnotherDimensionVetoesSlowdownButClipPlays(GameTestHelper helper) {
        var scene = scene(helper);
        var wire = KingCrimsonEraseFixture.listener(scene.user);
        scene.sturdy(scene.hunter(EntityType.ZOMBIE, 10.5D, 2.5D));
        var other = onlinePlayer(scene, "kc-slow-remote");
        moveToOtherDimension(scene, other);
        exempt(scene, entity -> entity == other);
        scene.guarded(() -> {
            helper.assertTrue(TimeImmunities.exemptFromSlow(other) && !TimeImmunities.exemptFromSlow(scene.user),
                    "Setup: only the player in the other dimension should answer the slowdown rule");
            begin(scene, SESSION, 30);
            assertSlowdown(scene, 20, false, "An immune player in another dimension vetoes slowdown at begin");
        });
        helper.runAfterDelay(5, () -> scene.guarded(() -> scene.press(null).foreseeAll()));
        helper.runAfterDelay(45, () -> scene.guarded(() -> {
            var begins = wire.payloads(EpitaphClipPayload.class).stream()
                    .filter(payload -> payload.kind() == EpitaphClipPayload.Kind.BEGIN)
                    .toList();
            helper.assertTrue(begins.size() == 1, "Expected one Manga clip BEGIN with an immune player online");
            var begin = begins.getFirst();
            var frames = wire.payloads(EpitaphPhantomFramePayload.class).stream()
                    .filter(frame -> frame.session() == begin.session()).map(EpitaphPhantomFramePayload::tick).toList();
            helper.assertTrue(frames.contains(EpitaphPhantomFramePayload.OPENING)
                    && frames.stream().filter(frame -> frame >= 0).toList()
                            .equals(IntStream.range(0, begin.lengthTicks()).boxed().toList()),
                    "The Manga clip did not send its opening and every playback frame");
            assertSlowdown(scene, 20, false, "Manga playback leaves the server rate unchanged");
            scene.finish("Cross-dimension slowdown immunity preserves Manga clip playback");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_ordinary_player")
    public static void ordinaryOnlinePlayerAllowsSlowdownAndExpiry(GameTestHelper helper) {
        var scene = scene(helper);
        var other = onlinePlayer(scene, "kc-slow-ordinary");
        helper.assertTrue(!TimeImmunities.exemptFromSlow(other), "Setup: the online player has no slowdown immunity");
        begin(scene, SESSION, 6);
        assertSlowdown(scene, 10, true, "An ordinary online player allows slowdown");
        helper.runAfterDelay(4, () -> assertSlowdown(scene, 10, true, "Slowdown lasts until its normal expiry"));
        helper.runAfterDelay(7, () -> {
            assertSlowdown(scene, 20, false, "Normal expiry restores the prior server rate");
            scene.finish("The ordinary slowdown lifecycle remains available");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_immune_stand")
    public static void lateSummonedImmuneStandRestoresPriorRate(GameTestHelper helper) {
        var scene = scene(helper);
        var other = onlinePlayer(scene, "kc-slow-stand");
        var power = PowerClass.STAND.attachGet(other);
        var type = KingCrimsonAddon.KING_CRIMSON.get();
        power.setStand(type);
        exempt(scene, entity -> entity instanceof StandEntity stand && stand.getUser() == other);
        helper.assertTrue(!power.isSummoned() && !TimeImmunities.exemptFromSlow(other),
                "Setup: the Stand starts unsummoned and its user is not immune");
        begin(scene, SESSION, 30);
        begin(scene, SESSION + 1, 30);
        assertSlowdown(scene, 10, true, "Both clips start before the exempt Stand is summoned");
        helper.runAfterDelay(2, () -> scene.guarded(() -> {
            helper.assertTrue(type.summon(other, power), "Setup: the Stand summon failed");
            var stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && TimeImmunities.exemptFromSlow(stand)
                    && !TimeImmunities.exemptFromSlow(other), "Setup: only the summoned Stand is immune");
            scene.base.track(stand);
        }));
        helper.runAfterDelay(4, () -> {
            assertSlowdown(scene, 20, false, "The shared server tick restores the prior rate as soon as an exempt Stand appears");
            scene.finish("A late Stand releases all active clip slowdowns");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_epitaph_slow_world_effect")
    public static void sharedSlowdownLeaseCanBeAlteredAndCancelledAcrossDimensions(GameTestHelper helper) {
        var scene = scene(helper);
        var server = scene.level.getServer();
        var operator = onlinePlayer(scene, "kc-slow-operator");
        moveToOtherDimension(scene, operator);
        ServerLevel remote = operator.serverLevel();
        var second = scene.base.player("kc-slow-second", 7.5D, 2.0D, 6.5D);
        scene.base.kingCrimson(second, 4);
        scene.base.onClose(() -> server.tickRateManager().setTickRate(20.0F));
        scene.guarded(() -> {
            begin(scene, SESSION, 30);
            EpitaphClipSlowdown.begin(server, scene.level, second.getUUID(), SESSION + 1, 30);
            Entry local = slowRow(scene.level);
            Entry shared = slowRow(remote);
            helper.assertTrue(local.key().equals(shared.key()) && shared.owner() == scene.user
                    && "tps".equals(shared.magnitude().unit()) && shared.magnitude().value() == 10.0D
                    && shared.bounds().min() == 2.0D && shared.bounds().max() == 20.0D,
                    "Overlapping clips publish one lease, including outside the caster's dimension");
            helper.assertTrue(!local.alter(operator, 8.0D) && !shared.alter(operator, 21.0D)
                    && !shared.alter(operator, 1.0D) && shared.alter(operator, 8.0D),
                    "Only the local row for the operator and the native clock range may change the shared lease");
            assertSlowdown(scene, 8.0F, true, "Altering the lease changes the real server tick rate");
            EpitaphClipSlowdown.endFor(SESSION);
            Entry handedOver = WorldEffects.find(remote, shared.key()).orElseThrow();
            helper.assertTrue(handedOver.owner() == second && handedOver.magnitude().value() == 8.0D,
                    "When the first clip ends, the same effective lease belongs to the remaining native caster");
            helper.assertTrue(shared.cancel(operator) && WorldEffects.find(remote, shared.key()).isEmpty(),
                    "Cancelling the shared lease removes it from WorldEffects");
            assertSlowdown(scene, 20.0F, false, "Native lease cleanup restores the prior tick rate");

            begin(scene, SESSION + 2, 30);
            Entry fresh = slowRow(remote);
            helper.assertTrue(!fresh.key().equals(shared.key()) && !shared.cancel(operator),
                    "Successive server rate leases do not reuse a selected row");
            server.tickRateManager().setTickRate(12.0F);
            helper.assertTrue(WorldEffects.find(remote, fresh.key()).isEmpty()
                    && !fresh.cancel(operator) && !fresh.alter(operator, 8.0D),
                    "An operator's replacement rate cannot be altered or restored by the old lease");
            EpitaphClipSlowdown.tick(server);
            assertSlowdown(scene, 12.0F, false, "Yielding leaves the operator's replacement rate untouched");
            scene.finish("WorldEffects operates the shared Epitaph tick-rate lease");
        });
    }

    private static Entry slowRow(ServerLevel level) {
        var rows = WorldEffects.list(level).stream()
                .filter(entry -> entry.key().modId().equals(KingCrimsonAddon.MOD_ID) && entry.type() == Type.SLOW_FIELD)
                .toList();
        if (rows.size() != 1) {
            throw new IllegalStateException("Expected one King Crimson shared slow row, found " + rows.size());
        }
        return rows.getFirst();
    }

    private static KingCrimsonEpitaphFixture scene(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-slow-caster");
        scene.base.onClose(TestOverrides.form(EpitaphForm.MANGA));
        scene.base.onClose(TestOverrides.slow(true, 0.5D, 30));
        helper.assertTrue(scene.level.getServer().tickRateManager().tickrate() == 20.0F && !EpitaphClipSlowdown.active(),
                "Setup: the server starts at its ordinary 20 TPS with no active clip slowdown");
        return scene;
    }

    private static void begin(KingCrimsonEpitaphFixture scene, int session, int ticks) {
        EpitaphClipSlowdown.begin(scene.level.getServer(), scene.level, scene.user.getUUID(), session, ticks);
    }

    private static void assertSlowdown(KingCrimsonEpitaphFixture scene, float expected, boolean active, String message) {
        scene.guarded(() -> {
            float rate = scene.level.getServer().tickRateManager().tickrate();
            scene.helper.assertTrue(rate == expected && EpitaphClipSlowdown.active() == active,
                    message + ". Actual rate " + rate + ", expected " + expected + ", active " + EpitaphClipSlowdown.active());
        });
    }

    private static void exempt(KingCrimsonEpitaphFixture scene, Predicate<Entity> predicate) {
        if (!ruleRegistered) {
            TimeImmunities.register(KingCrimsonAddon.id("epitaph_clip_slow_immunity_gametest"),
                    (entity, question, point) -> question == Question.EXEMPT_FROM_SLOW && slowExemption.test(entity));
            ruleRegistered = true;
        }
        slowExemption = predicate;
        scene.base.onClose(() -> slowExemption = NO_EXEMPTION);
    }

    private static void moveToOtherDimension(KingCrimsonEpitaphFixture scene, ServerPlayer player) {
        ServerLevel source = scene.level;
        ServerLevel destination = source.getServer().getLevel(source.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER);
        scene.helper.assertTrue(destination != null && destination != source, "Setup: a second server dimension is required");
        source.removePlayerImmediately(player, Entity.RemovalReason.CHANGED_DIMENSION);
        player.revive();
        player.setServerLevel(destination);
        destination.addDuringTeleport(player);
        scene.helper.assertTrue(player.level() == destination && destination.players().contains(player)
                && !source.players().contains(player), "Setup: the online player must be in the second dimension");
    }

    /** A fixture player uses the real login path with an in-memory channel that discards outgoing packets. */
    private static ServerPlayer onlinePlayer(KingCrimsonEpitaphFixture scene, String name) {
        var server = scene.level.getServer();
        var online = server.getPlayerList();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var options = ClientInformation.createDefault();
        var player = new ServerPlayer(server, scene.level, profile, options);
        var position = scene.spot(5.5D, 2.0D, 4.5D);
        player.moveTo(position.x, position.y, position.z, -90.0F, 0.0F);
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener, boolean flush) {}
        };
        var channel = new EmbeddedChannel(new UnconfiguredPipelineHandler.Inbound(), connection);
        scene.base.onClose(() -> {
            try {
                if (online.getPlayer(player.getUUID()) == player) {
                    online.remove(player);
                }
            } finally {
                channel.finishAndReleaseAll();
            }
        });
        NetworkRegistry.configureMockConnection(connection);
        online.placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, options, false, ConnectionType.NEOFORGE));
        player.setGameMode(GameType.SURVIVAL);
        scene.helper.assertTrue(online.getPlayers().contains(player) && online.getPlayer(player.getUUID()) == player
                        && player.level() == scene.level,
                "Setup: the fixture player must be online");
        scene.helper.onEachTick(() -> {
            if (!player.isRemoved() && !player.hasDisconnected()) {
                player.doTick();
            }
        });
        return player;
    }
}
