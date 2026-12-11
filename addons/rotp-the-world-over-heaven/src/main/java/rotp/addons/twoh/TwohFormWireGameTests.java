package rotp.addons.twoh;

import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.FormResult;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFormWireGameTests {
    private TwohFormWireGameTests() {}

    @GameTest(template = "empty")
    public static void b37FormResultCountSurvivesTheArmPacket(GameTestHelper helper) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var operation = new Operation(1, TargetMode.CROSSHAIR, 0, -1, -1, false,
                    new ResultRef(FormKind.ITEM, 32, 17), -1);
            var arm = new OverwriteClientPayloads.Arm(SessionNonce.from(UUID.randomUUID()),
                    new TargetRef(TargetKind.CROSSHAIR, -1), operation, -1);
            OverwriteClientPayloads.Arm.STREAM_CODEC.encode(buf, arm);
            var decoded = OverwriteClientPayloads.Arm.STREAM_CODEC.decode(buf);
            helper.assertValueEqual(decoded.operation().result().formResult(), new FormResult(FormKind.ITEM, 32, 17),
                    "FORM must carry the item count from the registry-index request");
            helper.assertValueEqual(new ResultRef(FormKind.BLOCK, 12).formResult(), new FormResult(FormKind.BLOCK, 12, 1),
                    "The original constructor still denotes one result");
            helper.succeed();
        } finally {
            buf.release();
        }
    }
}
