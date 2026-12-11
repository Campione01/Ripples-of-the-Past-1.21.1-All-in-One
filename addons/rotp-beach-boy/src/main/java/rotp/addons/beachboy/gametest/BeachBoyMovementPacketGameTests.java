package rotp.addons.beachboy.gametest;

import java.util.UUID;
import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.util.BeachBoyStandUtil;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyMovementPacketGameTests {
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void hookedPlayerMovementKeepsNativePacketAdmission(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 3, 1)));
        var owner = helper.spawn(EntityType.HUSK, new BlockPos(1, 3, 1));
        owner.setPos(origin.add(0, 0, 4));
        var hook = new BeachBoyHookEntity(level, owner);
        try (var client = new PacketClient(helper)) {
            var player = client.player;
            player.connection.teleport(origin.x, origin.y, origin.z, 10.0F, 5.0F);
            player.setYHeadRot(10.0F);
            hook.embedIn(player, false);
            hook.setRemoteControlled(true);
            helper.assertTrue(level.addFreshEntity(hook) && BeachBoyStandUtil.isRemotePuppeted(player),
                    "Fixture did not establish a remote hook");

            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(45.0F, 12.0F, false));
            assertLook(helper, player, 10.0F, 5.0F, "A queued teleport admitted a hooked player's look");
            client.acknowledgeTeleport(helper);
            helper.assertTrue(player.position().equals(origin), "The hooked player did not finish the native teleport");

            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(50.0F, -12.0F, false));
            assertLook(helper, player, 50.0F, -12.0F, "The hooked player lost legal rotation after teleport confirmation");
            Vec3 walk = origin.add(0.125, 0, 0);
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                    walk.x, walk.y, walk.z, 60.0F, -20.0F, false));
            assertLook(helper, player, 60.0F, -20.0F, "A legal position-and-look packet lost the hooked player's look");
            helper.assertTrue(player.position().equals(origin), "A hooked player committed a walking position");

            Boat boat = EntityType.BOAT.create(level);
            boat.setPos(origin);
            try {
                helper.assertTrue(level.addFreshEntity(boat) && player.startRiding(boat, true)
                                && boat.getControllingPassenger() == player,
                        "Fixture did not establish a controlled vehicle");
                client.acknowledgeTeleport(helper);
                player.connection.tick();
                helper.assertTrue(BeachBoyStandUtil.isRemotePuppeted(player), "Fixture lost the hook while riding");
                Vec3 boatStart = boat.position();
                Vec3 boatTarget = boatStart.add(0.125, 0, 0);
                moveVehicle(player, boat, boatTarget);
                helper.assertTrue(boat.position().equals(boatStart), "A hooked player moved a controlled vehicle");

                hook.setRemoteControlled(false);
                moveVehicle(player, boat, boatTarget);
                helper.assertTrue(boat.position().distanceToSqr(boatTarget) < 1.0E-10,
                        "A vehicle could not move after remote control ended");
            }
            finally {
                player.stopRiding();
                boat.discard();
            }

            player.connection.teleport(origin.x, origin.y, origin.z, 60.0F, -20.0F);
            client.acknowledgeTeleport(helper);
            player.connection.resetPosition();
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(walk.x, walk.y, walk.z, false));
            helper.assertTrue(player.position().distanceToSqr(walk) < 1.0E-10,
                    "The player could not walk after remote control ended");

            hook.snapToHost();
            hook.setRemoteControlled(true);
            player.setYHeadRot(60.0F);
            player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                    Double.NaN, walk.y, walk.z, 80.0F, -30.0F, false));
            helper.assertTrue(client.connection.disconnected, "Native validation did not reject the invalid position");
            assertLook(helper, player, 60.0F, -20.0F, "An invalid position packet changed the hooked player's look");
        }
        finally {
            hook.discard();
            owner.discard();
        }
        helper.succeed();
    }

    private static void assertLook(GameTestHelper helper, ServerPlayer player, float yaw, float pitch, String message) {
        helper.assertTrue(player.getYRot() == yaw && player.getYHeadRot() == yaw && player.getXRot() == pitch, message);
    }

    private static void moveVehicle(ServerPlayer player, Boat boat, Vec3 position) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeDouble(position.x);
            buffer.writeDouble(position.y);
            buffer.writeDouble(position.z);
            buffer.writeFloat(boat.getYRot());
            buffer.writeFloat(boat.getXRot());
            player.connection.handleMoveVehicle(ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buffer));
        }
        finally {
            buffer.release();
        }
    }

    private static final class PacketClient implements AutoCloseable {
        private final Recorder connection = new Recorder();
        private final EmbeddedChannel channel = new EmbeddedChannel(connection);
        private final ServerPlayer player;

        private PacketClient(GameTestHelper helper) {
            var level = helper.getLevel();
            var profile = new GameProfile(UUID.randomUUID(), "bb-move-packet");
            var cookie = CommonListenerCookie.createInitial(profile, false);
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
        }

        private void acknowledgeTeleport(GameTestHelper helper) {
            var teleport = connection.teleport;
            helper.assertTrue(teleport != null, "Fixture did not receive a native position packet");
            connection.teleport = null;
            player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.getId()));
        }

        @Override
        public void close() {
            try {
                if (!connection.disconnected) {
                    player.connection.disconnect(Component.empty());
                }
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }
    }

    private static final class Recorder extends Connection {
        private ClientboundPlayerPositionPacket teleport;
        private boolean disconnected;

        private Recorder() {
            super(PacketFlow.SERVERBOUND);
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener, boolean flush) {
            if (packet instanceof ClientboundPlayerPositionPacket position) {
                teleport = position;
            }
            else if (packet instanceof ClientboundDisconnectPacket) {
                disconnected = true;
            }
            super.send(packet, listener, flush);
        }
    }
}
