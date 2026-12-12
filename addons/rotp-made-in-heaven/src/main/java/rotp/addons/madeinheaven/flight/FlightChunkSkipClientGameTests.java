package rotp.addons.madeinheaven.flight;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import com.google.gson.JsonParser;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.control.FlightTransitHandoff;
import rotp.core.api.control.FlightTransitHandoff.Body;

@GameTestHolder(FlightChunkSkipClientGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class FlightChunkSkipClientGameTests {
    static final String NAMESPACE = "rotp_mih_dash";

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "mihFlightKeyLabel")
    public static void flightToggleLabelFitsTheVanillaControlsRow(GameTestHelper helper) throws IOException {
        try (var input = FlightChunkSkipClientGameTests.class.getResourceAsStream("/assets/rotp_mih/lang/en_us.json");
                var reader = new InputStreamReader(java.util.Objects.requireNonNull(input), StandardCharsets.UTF_8)) {
            String label = JsonParser.parseReader(reader).getAsJsonObject().get("rotp_mih.key.flightChunkSkip").getAsString();
            // The tested 480-wide controls screen has 209 pixels before the bind button.
            // An ASCII bitmap glyph uses at most eight pixels and one pixel of advance.
            helper.assertTrue(label.length() * 9 <= 209, "The English flight toggle label overlaps its key button");
        }
        helper.succeed();
    }

    private FlightChunkSkipClientGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "mihFlightChunkSkipClient")
    public static void sameAreaUsesLiveCacheAndMatchingTeleport(GameTestHelper helper) {
        ChunkPos liveCenter = new ChunkPos(11, -7);
        ChunkPos edge = new ChunkPos(12, -7);
        Set<ChunkPos> cached = new HashSet<>(List.of(liveCenter, edge));
        FlightTransitHandoff handoff = new FlightTransitHandoff(23,
                new ChunkPos(11, -7), List.of(liveCenter, edge));

        handoff.receiveTeleport(22);
        helper.assertTrue(!handoff.clientReady(liveCenter, cached::contains),
                "A previous teleport must not authorize this landing");
        handoff.receiveTeleport(23);
        helper.assertTrue(handoff.clientReady(liveCenter, cached::contains),
                "Turning back into cached terrain must work with no new center or chunk packets");
        helper.assertTrue(!handoff.canReleaseView(liveCenter, cached::contains),
                "The camera must wait for the server's confirmation of the matching vanilla ACK");
        handoff.confirmServerFinish();
        helper.assertTrue(!handoff.canReleaseView(new ChunkPos(11, -8), cached::contains),
                "A cache centered somewhere else has not reached the committed landing");
        cached.remove(edge);
        helper.assertTrue(!handoff.canReleaseView(liveCenter, cached::contains),
                "An evicted standing-box chunk must be present again when the view is released");
        cached.add(edge);
        helper.assertTrue(handoff.canReleaseView(liveCenter, cached::contains),
                "The committed view must return as soon as the current cache and server ACK agree");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "mihFlightChunkSkipClient")
    public static void vanillaRelativeTeleportUsesAuthoritativeBody(GameTestHelper helper) {
        Body anchor = new Body(new Vec3(24, 340, -16), 115.0F, -21.0F);
        ClientboundPlayerPositionPacket relative = new ClientboundPlayerPositionPacket(
                5, -6, 8, 11.0F, 7.0F, RelativeMovement.ALL, 24);
        ClientboundPlayerPositionPacket rebased = anchor.resolve(relative);
        assertTeleport(helper, rebased, new Vec3(29, 334, -8), 126.0F, -14.0F, 24);

        Body committed = new Body(new Vec3(-207, 74, 112), 47.0F, 2.0F);
        ClientboundPlayerPositionPacket mixed = new ClientboundPlayerPositionPacket(
                2, 83, 105, 5.0F, -34.0F, Set.of(RelativeMovement.X, RelativeMovement.Y_ROT), 25);
        assertTeleport(helper, committed.resolve(mixed), new Vec3(-205, 83, 105), 52.0F, -34.0F, 25);
        helper.assertTrue(anchor.resolve(rebased) == rebased, "An absolute correction must pass straight through");
        helper.succeed();
    }

    private static void assertTeleport(GameTestHelper helper, ClientboundPlayerPositionPacket packet,
            Vec3 position, float yaw, float pitch, int id) {
        helper.assertTrue(new Vec3(packet.getX(), packet.getY(), packet.getZ()).equals(position)
                        && packet.getYRot() == yaw && packet.getXRot() == pitch,
                "A relative correction must use the last body position and rotation on each relative axis");
        helper.assertTrue(packet.getId() == id && packet.getRelativeArguments().isEmpty(),
                "The vanilla handler must receive an absolute pose with the original acknowledgement ID");
    }
}
