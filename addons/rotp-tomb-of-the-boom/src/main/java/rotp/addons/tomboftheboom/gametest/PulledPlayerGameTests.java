package rotp.addons.tomboftheboom.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.network.s2c.MotionImpulsePayload;

/** The chain and the magnetism pull a player on top of the steps they make; the server knows none of those. */
@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PulledPlayerGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;
    // apart from the others: while a real player is in the level, monsters far from them despawn
    private static final String BATCH = "tombPulledPlayer";

    private PulledPlayerGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, batch = BATCH)
    public static void theChainPullsAPlayerOnTopOfTheirSteps(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 7, 8);
        List<Packet<?>> sent = new ArrayList<>();
        ServerPlayer right = player(h, sent);
        h.assertTrue(!Magnetism.select(user, left) && Magnetism.select(user, right), "Could not bind both ends");
        assertPulled(h, right, sent, "chain");
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40, batch = BATCH)
    public static void theMagnetismPullsAPlayerOnTopOfTheirSteps(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow left = SandGameTests.cow(h, 8, 8);
        List<Packet<?>> sent = new ArrayList<>();
        ServerPlayer right = player(h, sent);
        Magnetism.mark(user, left);
        Magnetism.mark(user, right);
        assertPulled(h, right, sent, "magnetism");
    }

    private static ServerPlayer player(GameTestHelper h, List<Packet<?>> sent) {
        ServerPlayer player = GameTestPlayers.addServerPlayer(h, "PulledPlayer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(17, 3, 8))), sent::add);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.hurtMarked = false;
        sent.clear();
        return player;
    }

    private static void assertPulled(GameTestHelper h, ServerPlayer player, List<Packet<?>> sent, String what) {
        h.runAfterDelay(4, () -> {
            try {
                h.assertTrue(!player.hurtMarked && sent.stream().noneMatch(ClientboundSetEntityMotionPacket.class::isInstance),
                        "The " + what + " sends a player a motion in place of their steps");
                List<MotionImpulsePayload> pulls = sent.stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                        .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                        .filter(MotionImpulsePayload.class::isInstance).map(MotionImpulsePayload.class::cast).toList();
                h.assertTrue(!pulls.isEmpty() && pulls.stream().allMatch(pull -> pull.x() < 0),
                        "The " + what + " sent the player these pulls: " + pulls);
            }
            finally {
                player.discard();
            }
            h.succeed();
        });
    }
}
