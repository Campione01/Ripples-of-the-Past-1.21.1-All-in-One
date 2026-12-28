package rotp.addons.twoh.overwrite.conversion.relations;

import java.util.Objects;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphFrogGameTests {
    private static final BlockPos PREY_POS = new BlockPos(3, 2, 2);
    private static final Vec3 FROG_POS = new Vec3(2.4, 2.0, 2.5);

    private MorphFrogGameTests() {}

    @GameTest(template = "empty", batch = "twohMorphFrog", timeoutTicks = 200)
    public static void frogTongueKillsMorphWithoutRemovingPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var frog = Objects.requireNonNull(EntityType.FROG.create(level));
        TwohTestIsolation.of(helper).allow(frog);
        buildHuntLane(helper);
        var scene = new Scene(helper, frog);
        var frogPos = helper.absoluteVec(FROG_POS);
        var preyPos = helper.absoluteVec(Vec3.atBottomCenterOf(PREY_POS));
        frog.moveTo(frogPos.x, frogPos.y, frogPos.z, 0, 0);

        var player = scene.player();
        helper.assertFalse(MorphBrainRelations.isFrogPrey(frog, player), "Unmorphed player was eligible prey");
        helper.assertTrue(ConversionMorphs.apply(player, EntityType.MAGMA_CUBE, false)
                && MorphBrainRelations.isFrogPrey(frog, player), "Small Magma Cube form was ineligible");
        var scale = Objects.requireNonNull(player.getAttribute(Attributes.SCALE));
        double normalScale = scale.getBaseValue();
        scale.setBaseValue(normalScale * 2.0);
        player.refreshDimensions();
        helper.assertFalse(MorphBrainRelations.isFrogPrey(frog, player), "Enlarged Magma Cube form was eligible prey");
        scale.setBaseValue(normalScale);
        player.refreshDimensions();

        helper.startSequence().thenExecuteAfter(65, () -> {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.SLIME, false), "Could not apply Slime form");
            player.setHealth(0.5F);
            frog.getBrain().setMemory(MemoryModuleType.LONG_JUMP_COOLDOWN_TICKS, 200);
            helper.assertTrue(level.addFreshEntity(frog), "Could not add the native frog fixture");
        }).thenWaitUntil(() -> helper.assertTrue(frog.getBrain().isMemoryValue(MemoryModuleType.ATTACK_TARGET, player),
                "The native frog Brain did not select the Slime form"))
                .thenExecute(() -> {
                    if (frog.getTongueTarget().isEmpty()) {
                        // An idle stroll may claim WALK_TARGET before the first native sensor scan.
                        frog.getNavigation().stop();
                        frog.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                        frog.getBrain().eraseMemory(MemoryModuleType.PATH);
                        frog.moveTo(frogPos.x, frogPos.y, frogPos.z, 0, 0);
                        frog.setDeltaMovement(Vec3.ZERO);
                        player.setPos(preyPos);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(frog.getPose() == Pose.USING_TONGUE && frog.getTongueTarget().orElse(null) == player,
                        "Native frog tongue did not catch the selected Slime form"))
                .thenWaitUntil(() -> helper.assertTrue(player.isDeadOrDying(), "Native frog tongue did not deal lethal damage"))
                .thenExecute(() -> {
                    var source = player.getLastDamageSource();
                    helper.assertTrue(source != null && source.getEntity() == frog, "Player death did not come from the native frog attack");
                    helper.assertTrue(!player.isRemoved() && level.getEntity(player.getId()) == player,
                            "The native prey-removal path detached the dead player before respawn");
                    player.connection.handleClientCommand(
                            new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                    var respawned = scene.player();
                    helper.assertTrue(respawned != player && respawned.isAlive() && respawned.connection.player == respawned,
                            "The player's native respawn lifecycle did not finish");
                }).thenSucceed();
    }

    private static void buildHuntLane(GameTestHelper helper) {
        for (int x = 1; x <= 4; x++) {
            for (int z = 1; z <= 3; z++) {
                helper.setBlock(x, 1, z, Blocks.STONE);
                var block = x == 1 || x == 4 || z != 2 ? Blocks.STONE : Blocks.AIR;
                helper.setBlock(x, 2, z, block);
                helper.setBlock(x, 3, z, block);
            }
        }
    }

    private static final class Scene implements GameTestListener {
        private final UUID identity = UUID.randomUUID();
        private final PlayerList players;
        private final EmbeddedChannel channel;
        private final Frog frog;

        private Scene(GameTestHelper helper, Frog frog) {
            this.frog = frog;
            var level = helper.getLevel();
            var server = level.getServer();
            players = server.getPlayerList();
            var profile = new GameProfile(identity, "frog" + identity.toString().substring(0, 8));
            var info = ClientInformation.createDefault();
            var player = new ServerPlayer(server, level, profile, info);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            helper.testInfo.addListener(this);
            NetworkRegistry.configureMockConnection(connection);
            players.placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, info, false, ConnectionType.NEOFORGE));
            TwohTestIsolation.of(helper).guard(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(PREY_POS)));
            player.setRespawnPosition(level.dimension(), helper.absolutePos(PREY_POS), 0, true, false);
        }

        private ServerPlayer player() {
            return players.getPlayer(identity);
        }

        private void close() {
            try {
                frog.discard();
                var active = player();
                if (active != null) {
                    players.remove(active);
                }
            } finally {
                channel.finishAndReleaseAll();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
