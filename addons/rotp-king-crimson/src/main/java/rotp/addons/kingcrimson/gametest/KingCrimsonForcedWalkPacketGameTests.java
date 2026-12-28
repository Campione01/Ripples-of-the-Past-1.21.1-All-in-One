package rotp.addons.kingcrimson.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.core.api.control.PlayerSteering;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonForcedWalkPacketGameTests {
    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_forced_walk_teleport_admission")
    public static void forcedWalkKeepsNativeTeleportAdmission(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.fixture.guarded(() -> {
            var session = scene.begin();
            scene.fixture.rule(refusalOfAnotherMind(scene.walker) == PlayerSteering.Refusal.HELD,
                    "Another mind may take a body that is walked along its foreseen track");
            advancePastTeleportTimeout(scene.walker);
            advancePastTeleportTimeout(scene.rider);
            Vec3 walkStart = scene.walker.position();
            Vec3 boatStart = scene.boat.position();
            Vec3 walkTarget = walkStart.add(0.125D, 0, 0);
            Vec3 boatTarget = boatStart.add(0.125D, 0, 0);
            float trackYaw = scene.walker.getYRot();
            float trackPitch = scene.walker.getXRot();
            var walkWire = KingCrimsonEraseFixture.listener(scene.walker);
            var rideWire = KingCrimsonEraseFixture.listener(scene.rider);
            int walkPackets = walkWire.sentCount();
            int ridePackets = rideWire.sentCount();

            movePlayer(scene.walker, walkTarget);
            moveVehicle(scene.rider, scene.boat, boatTarget);
            scene.fixture.rule(walkWire.sentSince(walkPackets).stream().anyMatch(ClientboundPlayerPositionPacket.class::isInstance),
                    "Player movement did not retry the expired native teleport during forced walk");
            scene.fixture.rule(rideWire.sentSince(ridePackets).stream().anyMatch(ClientboundPlayerPositionPacket.class::isInstance),
                    "Vehicle movement did not retry the expired native teleport during forced walk");
            scene.fixture.rule(rideWire.sentSince(ridePackets).stream().noneMatch(ClientboundMoveVehiclePacket.class::isInstance),
                    "Vehicle movement sent a correction before native teleport confirmation");

            KingCrimsonEpitaphFixture.acceptTeleport(scene.walker);
            KingCrimsonEpitaphFixture.acceptTeleport(scene.rider);
            ridePackets = rideWire.sentCount();
            movePlayer(scene.walker, walkTarget);
            moveVehicle(scene.rider, scene.boat, boatTarget);
            scene.fixture.rule(scene.walker.position().equals(walkStart) && scene.walker.getYRot() == trackYaw
                    && scene.walker.getXRot() == trackPitch, "A legal player packet displaced the forced walk or rotated its body");
            scene.fixture.rule(scene.boat.position().equals(boatStart), "A legal vehicle packet displaced the forced walk");
            scene.fixture.rule(rideWire.sentSince(ridePackets).stream().anyMatch(ClientboundMoveVehiclePacket.class::isInstance),
                    "A controlled vehicle received no position correction during forced walk");

            scene.walker.getInventory().selected = 0;
            scene.walker.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(1));
            scene.fixture.rule(scene.walker.getInventory().selected == 0, "A selected-slot packet escaped the forced walk");

            session.end(EpitaphEnd.CANCELLED);
            scene.fixture.rule(refusalOfAnotherMind(scene.walker) == null,
                    "A player who is walked no more is still reported as held");
            KingCrimsonEpitaphFixture.acceptTeleport(scene.walker);
            KingCrimsonEpitaphFixture.acceptTeleport(scene.rider);
            scene.walker.connection.tick();
            scene.rider.connection.tick();
            walkTarget = scene.walker.position().add(0.125D, 0, 0);
            boatTarget = scene.boat.position().add(0.125D, 0, 0);
            movePlayer(scene.walker, walkTarget);
            moveVehicle(scene.rider, scene.boat, boatTarget);
            scene.fixture.rule(scene.walker.position().distanceToSqr(walkTarget) < 1.0E-10,
                    "A legal player packet could not move after forced walk ended");
            scene.fixture.rule(scene.boat.position().distanceToSqr(boatTarget) < 1.0E-10,
                    "A legal vehicle packet could not move after forced walk ended");
            scene.fixture.finish("Forced walk preserves native teleport admission");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "kc_forced_walk_packet_validation")
    public static void forcedWalkKeepsNativeMovementValidation(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.fixture.guarded(() -> {
            scene.begin();
            Vec3 walkStart = scene.walker.position();
            Vec3 boatStart = scene.boat.position();
            movePlayer(scene.walker, new Vec3(Double.NaN, walkStart.y, walkStart.z));
            moveVehicle(scene.rider, scene.boat, new Vec3(Double.NaN, boatStart.y, boatStart.z));
            scene.fixture.rule(disconnectedFor(scene.walker, "multiplayer.disconnect.invalid_player_movement"),
                    "Forced walk swallowed native invalid player movement validation");
            scene.fixture.rule(disconnectedFor(scene.rider, "multiplayer.disconnect.invalid_vehicle_movement"),
                    "Forced walk swallowed native invalid vehicle movement validation");
            scene.fixture.rule(scene.walker.position().equals(walkStart) && scene.boat.position().equals(boatStart),
                    "An invalid movement packet changed the player or vehicle position");
            scene.fixture.finish("Forced walk preserves native movement validation");
        });
    }

    private static boolean disconnectedFor(ServerPlayer player, String key) {
        return KingCrimsonEraseFixture.listener(player).sentSince(0).stream()
                .anyMatch(packet -> packet instanceof ClientboundDisconnectPacket disconnect
                        && disconnect.reason().equals(Component.translatable(key)));
    }

    private static PlayerSteering.Refusal refusalOfAnotherMind(ServerPlayer body) {
        return PlayerSteering.ask(body, PlayerSteering.Claim.full(KingCrimsonAddon.id("test_mind"), null, 20, 0, false, false));
    }

    private static void advancePastTeleportTimeout(ServerPlayer player) {
        for (int tick = 0; tick <= 20; tick++) {
            player.connection.tick();
        }
    }

    private static void movePlayer(ServerPlayer player, Vec3 target) {
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                target.x, target.y, target.z, 45.0F, 15.0F, true));
    }

    private static void moveVehicle(ServerPlayer rider, Boat boat, Vec3 target) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeDouble(target.x);
            buffer.writeDouble(target.y);
            buffer.writeDouble(target.z);
            buffer.writeFloat(boat.getYRot());
            buffer.writeFloat(boat.getXRot());
            rider.connection.handleMoveVehicle(ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buffer));
        }
        finally {
            buffer.release();
        }
    }

    private static final class Scene {
        private final KingCrimsonEpitaphFixture fixture;
        private final ServerPlayer walker;
        private final ServerPlayer rider;
        private final Boat boat;

        private Scene(GameTestHelper helper) {
            fixture = new KingCrimsonEpitaphFixture(helper, "kc-move-caster", 4, 12, 8);
            fixture.budget(0);
            fixture.noReflexErase();
            walker = fixture.base.wiredPlayer("kc-move-walker", 5.5D, 2.0D, 2.5D);
            rider = fixture.base.wiredPlayer("kc-move-rider", 8.5D, 2.0D, 5.5D);
            boat = EntityType.BOAT.create(fixture.level);
            boat.setPos(fixture.spot(8.5D, 2.0D, 5.5D));
            fixture.thing(boat);
            helper.assertTrue(rider.startRiding(boat, true) && boat.getControllingPassenger() == rider,
                    "Setup: rider did not control the boat");
        }

        private EpitaphSession begin() {
            var session = fixture.predict(walker, rider, boat);
            fixture.helper.assertTrue(EpitaphSessions.isWalked(walker) && EpitaphSessions.isWalked(rider)
                    && rider.getRootVehicle() == boat, "Setup: the walker and rider were not both forced to follow Epitaph");
            return session;
        }
    }
}
