package rotp.addons.madeinheaven.state;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.state.MadeInHeavenUniverseGameTests.Scene;
import rotp.core.customobjects.AfterimageEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.packet.TrStaminaPacket;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The run over water and lava as it is played: the server's owner and the body his client moves both go by the game's
 * own travel, tick after tick, each knowing of the other only what is sent.
 */
@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class MadeInHeavenSprintGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final double SURFACE_TOLERANCE = 1.0E-5D;
    private static final float STEP_COST = 2.0F;

    private MadeInHeavenSprintGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihLiquidSprint")
    public static void theSprintStaysOnStillWaterOnBothSidesAndIsPaidOnceATick(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); Pond pond = new Pond(helper, Blocks.WATER);
                Runner runner = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
            runner.land();
            double from = runner.client.getZ();
            for (int tick = 1; tick <= 40; tick++) {
                runner.client.zza = 1.0F;
                runner.tick();
                runner.requireOnSurface("sprinting, tick " + tick);
                // the first tick's bar still shows the landing
                helper.assertTrue(tick == 1 || Math.abs(runner.stepPaid - STEP_COST) < 0.01F,
                        "The run took " + runner.stepPaid + " beside the movement's own cost in tick " + tick);
            }
            helper.assertTrue(runner.client.getZ() - from > 8.0D,
                    "Ran only " + (runner.client.getZ() - from) + " blocks: " + runner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihLiquidSprintLava")
    public static void theSprintStaysOnLavaWhichHarmsByOne(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); Pond pond = new Pond(helper, Blocks.LAVA);
                Runner runner = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
            runner.land();
            float health = runner.owner.getHealth();
            int blows = 0;
            // longer than a player who has just joined is spared
            for (int tick = 1; tick <= 100; tick++) {
                runner.tick();
                runner.requireOnSurface("on lava, tick " + tick);
                float now = runner.owner.getHealth();
                helper.assertTrue(now >= health - 1.0F && !runner.owner.isOnFire(),
                        "The lava took more than one: " + health + " -> " + now + ", on fire " + runner.owner.isOnFire());
                if (now < health) {
                    blows++;
                }
                health = now;
            }
            helper.assertTrue(blows > 0, "The lava did no harm");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihLiquidSprintEnds")
    public static void theRunnerSinksWithoutStaminaWithoutTheSprintAndBeforeThePhase(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); Pond pond = new Pond(helper, Blocks.WATER)) {
            try (Runner empty = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
                empty.land();
                empty.staminaBeforeMoving = 1.0F;
                empty.tick();
                empty.requireOnSurface("on the last point");
                helper.assertTrue(empty.power.getStamina() == 0.0F,
                        "The last step did not take the last point: " + empty.power.getStamina());
                empty.staminaBeforeMoving = 0.0F;
                empty.tick();
                empty.requireSunk("with an empty bar");
            }
            try (Runner stopped = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
                stopped.land();
                stopped.sprint(false);
                stopped.tick();
                stopped.requireSunk("no longer sprinting");
                helper.assertTrue(stopped.stepPaid < 0.01F, "Under water the run still took " + stopped.stepPaid);
            }
            try (Runner sneaking = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
                sneaking.land();
                sneaking.client.setShiftKeyDown(true);
                sneaking.owner.setShiftKeyDown(true);
                sneaking.tick();
                sneaking.requireSunk("sneaking");
            }
            // 1.16 asked for the price where the feet meet the surface, never of a swimmer
            try (Runner diver = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE)) {
                diver.putUnderWater();
                for (int tick = 1; tick <= 20; tick++) {
                    diver.client.zza = 1.0F;
                    diver.tick();
                    helper.assertTrue(diver.owner.isSprinting() && diver.client.isUnderWater() && diver.owner.isUnderWater(),
                            "Fixture: not swimming under water in tick " + tick + ": " + diver);
                    helper.assertTrue(tick == 1 || diver.stepPaid < 0.01F,
                            "The run took " + diver.stepPaid + " from a swimmer in tick " + tick);
                }
            }
            try (Runner early = new Runner(scene, pond, TimeAccelerationService.BUFF_PHASE - 1)) {
                early.requireSunk("a phase too early");
            }
        }
        helper.succeed();
    }

    /** A long basin above the structure, put back on close. */
    private static final class Pond implements AutoCloseable {
        private static final int LENGTH = 40;
        private static final int DEPTH = 4;
        private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

        final ServerLevel level;
        final double surface;
        final Vec3 start;
        private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();

        Pond(GameTestHelper helper, Block fluid) {
            level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(1, 14, 1));
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= LENGTH; z++) {
                    for (int y = 0; y <= DEPTH; y++) {
                        boolean wall = y == 0 || Math.abs(x) == 2 || z == -2 || z == LENGTH;
                        BlockPos pos = origin.offset(x, y, z);
                        before.put(pos, level.getBlockState(pos));
                        level.setBlock(pos, (wall ? Blocks.STONE : fluid).defaultBlockState(), FLAGS);
                    }
                }
            }
            BlockPos top = origin.above(DEPTH);
            surface = top.getY() + level.getFluidState(top).getHeight(level, top);
            start = new Vec3(origin.getX() + 0.5D, surface + 0.5D, origin.getZ() + 0.5D);
        }

        @Override
        public void close() {
            before.forEach((pos, state) -> level.setBlock(pos, state, FLAGS));
        }
    }

    /** What a client moves: a player who takes his rates from the attributes he was sent, and his stamina likewise. */
    private static final class ClientBody extends Player implements TimeFlowPlayerActions.SyncedBody {
        private ClientBody(ServerPlayer owner) {
            super(owner.level(), BlockPos.ZERO, 0.0F, owner.getGameProfile());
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

    private static final class Runner implements AutoCloseable {
        final Scene scene;
        final ServerPlayer owner;
        final ClientBody client;
        final StandPower power;
        /** What the last tick took from the bar beside the movement's own cost. */
        float stepPaid;
        /** Set on both sides after the bar's tick and before the move; negative for what the bar has. */
        float staminaBeforeMoving = -1.0F;
        private final Pond pond;
        private final StandPower clientPower;
        private final PlayerTeam apart;
        private final List<Packet<?>> sent = new ArrayList<>();
        private float movementBooked;

        Runner(Scene scene, Pond pond, int phase) {
            this.scene = scene;
            this.pond = pond;
            owner = scene.madeInHeaven("water-sprint");
            owner.setNoGravity(false);
            owner.moveTo(pond.start.x, pond.start.y, pond.start.z, 0.0F, 0.0F);
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            new ServerGamePacketListenerImpl(scene.server, connection, owner,
                    CommonListenerCookie.createInitial(owner.getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    sent.add(packet);
                }
            };
            owner.connection.resetPosition();
            power = StandPower.get(owner);
            power.setStamina(power.getMaxStamina() * 0.5F);

            client = new ClientBody(owner);
            client.moveTo(pond.start.x, pond.start.y, pond.start.z, 0.0F, 0.0F);
            client.setInvulnerable(true);
            clientPower = PowerClass.STAND.attachGet(client);
            clientPower.setStand(MadeInHeavenAddon.MADE_IN_HEAVEN.get());
            clientPower.setStamina(power.getStamina());
            // in one level the two bodies, which are one player, would push each other
            apart = owner.getScoreboard().addPlayerTeam("mih-run-" + owner.getId());
            apart.setCollisionRule(Team.CollisionRule.NEVER);
            owner.getScoreboard().addPlayerToTeam(owner.getScoreboardName(), apart);

            TimeAccelerationState climb = MadeInHeavenAddon.accelerationState(scene.level);
            climb.beginMergedClimb(owner.getUUID());
            climb.advance(phase);
            sprint(true);
            scene.helper.assertTrue(owner.isSprinting() && !power.isStaminaInfinite() && power.getSummonedStandEntity() == null,
                    "Setup: no sprinting owner with finite stamina and his Stand put away");
            sent.clear();
        }

        void sprint(boolean sprinting) {
            client.setSprinting(sprinting);
            owner.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(owner,
                    sprinting ? Action.START_SPRINTING : Action.STOP_SPRINTING));
        }

        /** One tick as the two sides run it: the owner, his connection, the acceleration, then his client. */
        void tick() {
            float before = power.getStamina();
            float gain = power.getStaminaTickGain();
            scene.level.tickNonPassenger(owner);
            stepPaid = before + gain - power.getStamina() - movementBooked;
            if (staminaBeforeMoving >= 0.0F) {
                power.setStamina(staminaBeforeMoving);
            }
            owner.connection.tick();
            TimeAccelerationService.tick(scene.server);
            movementBooked = owner.getDeltaMovement().equals(Vec3.ZERO) ? 0.0F
                    : power.getStaminaCostShare(owner.getSpeed() * 5.0F);
            receive();

            if (staminaBeforeMoving >= 0.0F) {
                clientPower.setStamina(staminaBeforeMoving);
            }
            client.tickCount++;
            client.tick();
            owner.connection.handleMovePlayer(
                    new ServerboundMovePlayerPacket.Pos(client.getX(), client.getY(), client.getZ(), client.onGround()));
            receive();
        }

        // ClientPacketListener.handleUpdateAttributes and the core's stamina packet
        private void receive() {
            for (Packet<?> packet : List.copyOf(sent)) {
                scene.helper.assertTrue(!(packet instanceof ClientboundPlayerPositionPacket),
                        "The server sent the runner back: " + this);
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof TrStaminaPacket stamina && stamina.entityId() == owner.getId()) {
                    clientPower.setStamina(stamina.stamina());
                }
                else if (packet instanceof ClientboundUpdateAttributesPacket attributes
                        && attributes.getEntityId() == owner.getId()) {
                    for (var snapshot : attributes.getValues()) {
                        AttributeInstance instance = client.getAttribute(snapshot.attribute());
                        if (instance != null) {
                            instance.setBaseValue(snapshot.base());
                            instance.removeModifiers();
                            snapshot.modifiers().forEach(instance::addTransientModifier);
                        }
                    }
                }
            }
            sent.clear();
        }

        void land() {
            for (int tick = 0; tick < 40 && !client.onGround(); tick++) {
                tick();
                // LocalPlayer ends the sprint of whoever is in shallow water, so a lift from inside comes too late
                scene.helper.assertTrue(!client.isInFluidType(), "Wet before the liquid carried: " + this);
            }
            // the server hears of the landing a tick later
            tick();
            requireOnSurface("landing");
        }

        void putUnderWater() {
            for (Player body : List.of(owner, client)) {
                body.moveTo(pond.start.x, pond.surface - 2.5D, pond.start.z, 0.0F, 0.0F);
            }
            owner.connection.resetPosition();
            // the eyes count as under water from the second look on
            tick();
            tick();
        }

        void requireOnSurface(String when) {
            scene.helper.assertTrue(client.onGround() && owner.onGround()
                            && Math.abs(client.getY() - pond.surface) < SURFACE_TOLERANCE
                            && Math.abs(owner.getY() - pond.surface) < SURFACE_TOLERANCE
                            && !client.isInFluidType() && !owner.isInFluidType() && owner.fallDistance == 0.0F,
                    "Not on the surface at " + pond.surface + ", " + when + ": " + this);
        }

        void requireSunk(String when) {
            for (int tick = 0; tick < 20; tick++) {
                tick();
            }
            scene.helper.assertTrue(client.isInFluidType() && owner.isInFluidType()
                            && client.getY() < pond.surface - 0.3D && owner.getY() < pond.surface - 0.3D,
                    "Still carried " + when + ": " + this);
        }

        @Override
        public String toString() {
            return "[client " + client.position() + (client.onGround() ? " on ground" : "")
                    + (client.isInFluidType() ? " in the liquid" : "") + "; server " + owner.position()
                    + (owner.onGround() ? " on ground" : "") + (owner.isInFluidType() ? " in the liquid" : "")
                    + "; stamina " + power.getStamina() + ", the client's " + clientPower.getStamina() + "]";
        }

        @Override
        public void close() {
            AfterimageEntity.removeAfterimages(owner);
            owner.getScoreboard().removePlayerTeam(apart);
            TimeAccelerationService.clear(scene.level, TimeAccelerationService.ClearReason.MANUAL);
            scene.offline(owner);
            owner.discard();
        }
    }
}
