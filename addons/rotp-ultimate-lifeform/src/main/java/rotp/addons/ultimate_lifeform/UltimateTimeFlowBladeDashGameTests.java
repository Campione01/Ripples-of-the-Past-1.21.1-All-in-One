package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateTimeFlowBladeDashGameTests {
    private static final int FILM_TICKS = 8;
    private static final float YAW = -45.0F;
    private static final float PITCH = -30.0F;

    private UltimateTimeFlowBladeDashGameTests() {}

    @GameTest(template = "empty", batch = "ultimate_time_flow_blade_dash", timeoutTicks = 20)
    public static void timeFlowBladeDashFollowsFilmTicks(GameTestHelper helper) {
        Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 84, 1)));
        Dash vanilla = dash(helper, start, 1.0F, null);
        helper.assertTrue(vanilla.filmPath().getFirst().horizontalDistance() > 1.0,
                "Fixture: the Survival player did not travel after launching");
        for (float rate : new float[] { 4.0F, 2.0F, 0.5F, 0.25F }) {
            dash(helper, start, rate, vanilla);
        }
        helper.succeed();
    }

    private static Dash dash(GameTestHelper helper, Vec3 start, float rate, Dash vanilla) {
        List<Vec3> path = new ArrayList<>();
        try (SyncedBodies bodies = new SyncedBodies(helper.getLevel(), start)) {
            ServerPlayer user = bodies.server;
            helper.assertTrue(bodies.level.addFreshEntity(user), "Fixture: could not add the server player");
            user.setGameMode(GameType.SURVIVAL);
            user.getAbilities().flying = false;
            user.connection.resetPosition();

            bodies.power = PowerClass.PLAYER_POWER.attachGet(user);
            helper.assertTrue(bodies.power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                    "Fixture: could not grant Ultimate Lifeform");
            UltimateLifeformData data = bodies.power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM)
                    .orElseThrow();
            double speedWithoutField = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
            if (rate != 1.0F) {
                bodies.field = TimeFlowFields.add(bodies.level.getServer(),
                        new TimeFlowFields.Field(UltimateLifeformAddon.id("gametest_time_flow_blade_dash"),
                                TimeFlowFields.Scope.dimension(bodies.level.dimension()), rate, entity -> entity == user));
            }

            // Let both bodies receive their field rate and start at an integral film tick.
            for (int wallTick = 0; wallTick < (int) (4 / rate); wallTick++) {
                bodies.tick();
            }
            helper.assertTrue(TimeFlowPlayerActions.motionRate(user) == rate
                            && TimeFlowPlayerActions.motionRate(bodies.twin) == rate
                            && Math.abs(user.getAttributeValue(Attributes.MOVEMENT_SPEED)
                                    - speedWithoutField * rate) < 0.000001,
                    "Fixture: the field's x" + rate + " movement speed did not reach both bodies");

            UltimateLifeformCombat.tickHeld(user, data, UltimateLifeformSpec.BLADE_DASH_ATTACK, 1);
            Vec3 launch = user.getDeltaMovement();
            Vec3 expectedLaunch = vanilla == null
                    ? Vec3.directionFromRotation(PITCH, YAW).scale(1.0 + 20.0 * speedWithoutField)
                    : vanilla.launch();
            helper.assertTrue(horizontalGap(expectedLaunch, launch) <= 0.000001,
                    "Blade Dash at x" + rate + " changed its vanilla-unit horizontal launch: expected "
                            + expectedLaunch + ", observed " + launch);

            // The player's own client leaps by itself, the tracker sends it no motion.
            new ServerEntity(bodies.level, user, 1, true, packet -> {}).sendChanges();
            helper.assertTrue(!bodies.deliverPackets(), "The server sends the dashing player a motion");
            UltimateLifeformCombat.leapBladeDash(bodies.twin);
            helper.assertTrue(horizontalGap(launch, bodies.twin.getDeltaMovement()) <= 0.0002,
                    "The dash on the player's own client is " + bodies.twin.getDeltaMovement() + ", on the server " + launch);

            Vec3 serverStart = user.position();
            Vec3 twinStart = bodies.twin.position();
            for (int wallTick = 0; wallTick < (int) (FILM_TICKS / rate); wallTick++) {
                bodies.tick();
                float filmTick = (wallTick + 1) * rate;
                Vec3 moved = user.position().subtract(serverStart);
                Vec3 twinMoved = bodies.twin.position().subtract(twinStart);
                helper.assertTrue(horizontalGap(moved, twinMoved) <= 0.002,
                        "Blade Dash at x" + rate + " diverged from the synced body at film tick " + filmTick
                                + ": server " + moved + ", synced " + twinMoved);
                if (vanilla == null) {
                    path.add(moved);
                }
                else if (filmTick == (int) filmTick) {
                    Vec3 expected = vanilla.filmPath().get((int) filmTick - 1);
                    helper.assertTrue(horizontalGap(expected, moved) <= 0.005,
                            "Blade Dash at x" + rate + " left the vanilla path at film tick " + filmTick
                                    + ": expected " + expected + ", observed " + moved);
                }
            }
            return new Dash(launch, path);
        }
    }

    private static double horizontalGap(Vec3 first, Vec3 second) {
        return Math.hypot(first.x - second.x, first.z - second.z);
    }

    private record Dash(Vec3 launch, List<Vec3> filmPath) {}

    private static final class SyncedBodies implements AutoCloseable {
        private final ServerLevel level;
        private final ServerPlayer server;
        private final SyncedPlayer twin;
        private final EmbeddedChannel channel;
        private final List<Packet<?>> sent = new ArrayList<>();
        private PlayerPower power;
        private UUID field;

        private SyncedBodies(ServerLevel level, Vec3 start) {
            this.level = level;
            GameProfile profile = new GameProfile(UUID.randomUUID(), "tf-blade-server");
            server = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            server.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, server,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    sent.add(packet);
                }
            };
            twin = new SyncedPlayer(level);
            prepare(server, start);
            prepare(twin, start.add(0.0, 0.0, 12.0));
        }

        private static void prepare(Player player, Vec3 start) {
            player.moveTo(start.x, start.y, start.z, YAW, PITCH);
            player.setNoGravity(true);
            player.setInvulnerable(true);
        }

        private void tick() {
            server.gameMode.tick();
            server.doTick();
            deliverPackets();
            twin.tick();
        }

        private boolean deliverPackets() {
            boolean receivedMotion = false;
            for (Packet<?> packet : sent) {
                if (packet instanceof ClientboundUpdateAttributesPacket attributes
                        && attributes.getEntityId() == server.getId()) {
                    applyAttributes(attributes);
                }
                else if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.getId() == server.getId()) {
                    applyMotion(motion);
                    receivedMotion = true;
                }
            }
            sent.clear();
            return receivedMotion;
        }

        private void applyAttributes(ClientboundUpdateAttributesPacket attributes) {
            RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ClientboundUpdateAttributesPacket.STREAM_CODEC.encode(wire, attributes);
                ClientboundUpdateAttributesPacket received = ClientboundUpdateAttributesPacket.STREAM_CODEC.decode(wire);
                for (ClientboundUpdateAttributesPacket.AttributeSnapshot snapshot : received.getValues()) {
                    AttributeInstance instance = twin.getAttribute(snapshot.attribute());
                    if (instance == null) {
                        continue;
                    }
                    instance.setBaseValue(snapshot.base());
                    instance.removeModifiers();
                    for (AttributeModifier modifier : snapshot.modifiers()) {
                        instance.addTransientModifier(modifier);
                    }
                }
            }
            finally {
                wire.release();
            }
        }

        private void applyMotion(ClientboundSetEntityMotionPacket motion) {
            FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
            try {
                ClientboundSetEntityMotionPacket.STREAM_CODEC.encode(wire, motion);
                ClientboundSetEntityMotionPacket received = ClientboundSetEntityMotionPacket.STREAM_CODEC.decode(wire);
                twin.lerpMotion(received.getXa(), received.getYa(), received.getZa());
            }
            finally {
                wire.release();
            }
        }

        @Override
        public void close() {
            try {
                if (field != null) {
                    TimeFlowFields.remove(level.getServer(), field);
                }
                if (power != null) {
                    power.setPowerType(null);
                }
            }
            finally {
                server.discard();
                channel.finishAndReleaseAll();
            }
        }
    }

    private static final class SyncedPlayer extends Player implements TimeFlowPlayerActions.SyncedBody {
        private SyncedPlayer(ServerLevel level) {
            super(level, BlockPos.ZERO, 0.0F, new GameProfile(UUID.randomUUID(), "tf-blade-synced"));
        }

        @Override
        public boolean isSpectator() {
            return false;
        }

        @Override
        public boolean isCreative() {
            return false;
        }
    }
}
