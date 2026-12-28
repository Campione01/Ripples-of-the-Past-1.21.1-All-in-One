package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.PageClose;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.TimeFlowAimPayloads.Reply;
import rotp.addons.twoh.net.TimeFlowAimPayloads.Request;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTimeFlowAimGameTests {
    private static final int SOULS = 100_000;
    private static final int AREA_TICKS = 41;

    private TwohTimeFlowAimGameTests() {}

    /** He looks around for the place; the click there is the write, and the area stays there when he turns and walks. */
    @GameTest(template = "empty", batch = "twoh_time_aim", timeoutTicks = 200)
    public static void d5TheClickOnThePlaceWritesTheTimeFlowThere(GameTestHelper helper) {
        var level = helper.getLevel();
        var replies = new ArrayList<Reply>();
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var pictures = new ArrayList<OverwriteFxPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof Reply reply) replies.add(reply);
                if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
                if (custom.payload() instanceof OverwriteFxPayload picture && picture.kind() == FxKind.CHARGE_START) {
                    pictures.add(picture);
                }
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection, Set.of(TimeFlowPayloads.Edit.TYPE.id(), TimeFlowPayloads.StatePart.TYPE.id()));
        var chunk = player.chunkPosition();
        Vec3 from = new Vec3(chunk.getMaxBlockX() - 1.5, player.getY() + 12, chunk.getMinBlockZ() + 7.5);
        player.setPos(from);
        player.setYRot(-90);
        player.setYHeadRot(-90);
        player.setXRot(0);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(player, power), "Could not summon TWOH for aim");
        TwohSoulEnergy.set(player, SOULS);
        helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "Could not open the Truth Page");
        var nonce = TwohOverwriteRuntime.state(player).session.nonce();
        var spec = new TimeFlowSpec(Scope.AREA, 1, 2, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
        var wall = BlockPos.containing(player.getEyePosition()).east(6);
        var before = level.getBlockState(wall);
        helper.testInfo.addListener(new GameTestListener() {
            private void cleanup() {
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
                level.setBlockAndUpdate(wall, before);
            }
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
        });
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());

        send(player, new TimeFlowPayloads.Edit(nonce, 1, TimeFlowPayloads.Purpose.AIM, spec));
        send(player, new PageClose(nonce));
        send(player, new Request(null, 2, false));
        var preview = replies.getLast();
        helper.assertTrue(preview.code() == Code.OK && wall.equals(preview.hit()) && !new ChunkPos(wall).equals(chunk),
                "Expected a hit in the next chunk at " + wall + ", got " + preview);
        player.setXRot(-90);
        send(player, new Request(null, 3, true));
        helper.assertTrue(replies.getLast().code() == Code.OUT_OF_REACH && charges.isEmpty() && TwohSoulEnergy.get(player) == SOULS,
                "Looking at places, or clicking on none, must not write: " + replies.getLast() + " " + charges);
        player.setXRot(0);
        send(player, new Request(null, 4, true));
        helper.assertTrue(replies.getLast().code() == Code.OK && charges.size() == 1
                        && charges.getFirst().phase() == ChargePhase.START && charges.getFirst().requiredTicks() == AREA_TICKS,
                "The click on the place must start the write: " + replies.getLast() + " " + charges);
        var ring = pictures.stream().filter(picture -> picture.casterEntityId() == player.getId()).toList();
        helper.assertTrue(ring.size() == 1 && wall.equals(ring.getFirst().targets().getFirst().position()),
                "The message of the charge must carry the place where the area will be: " + ring);

        helper.runAfterDelay(20, () -> {
            player.setPos(from.add(-TwohRaycast.POSITION_RANGE, 0, 0));
            player.setXRot(-90);
        });
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            var rows = TwohTimeFlow.rows(player);
            var center = new ChunkPos(wall);
            helper.assertTrue(rows.size() == 1 && rows.getFirst().chunkX() == center.x && rows.getFirst().chunkZ() == center.z
                            && charges.getLast().results().getFirst().code() == ResultCode.SUCCESS
                            && TwohSoulEnergy.get(player) == SOULS - preview.souls(),
                    "The area must be written once where he clicked: " + rows + " " + charges.getLast());
            send(player, new Request(null, 5, true));
            helper.assertTrue(replies.getLast().code() == Code.WRONG_TARGET, "A written area cannot be aimed again: " + replies.getLast());
            helper.succeed();
        });
    }

    private static void send(TwohMockPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }
}
