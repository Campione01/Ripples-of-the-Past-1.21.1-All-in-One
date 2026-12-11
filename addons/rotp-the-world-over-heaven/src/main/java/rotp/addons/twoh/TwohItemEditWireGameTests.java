package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemEditWireGameTests {
    private TwohItemEditWireGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void itemEditArmRetainsNonceTargetAndAllEditInputs(GameTestHelper helper) {
        var operation = new Operation(7, TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1);
        var target = new TargetRef(TargetKind.HELD_MAIN, -1);
        var nonce = SessionNonce.from(UUID.randomUUID());
        var input = new ItemEdit("HELD", List.of(
                new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 2),
                new EffectChoice(ResourceLocation.withDefaultNamespace("night_vision"), 1)),
                1_200, false, false, 250, false, true);
        var requested = new Arm(nonce, target, operation, -1, List.of(), input);
        assertRoundTrip(helper, requested);
        assertRoundTrip(helper, new Arm(nonce, target, operation, -1));
        helper.succeed();
    }

    private static void assertRoundTrip(GameTestHelper helper, Arm arm) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Arm.STREAM_CODEC.encode(buffer, arm);
            helper.assertValueEqual(Arm.STREAM_CODEC.decode(buffer), arm, "Item editor arm packet changed inputs");
            helper.assertValueEqual(buffer.readableBytes(), 0, "Item editor arm decoder left data unread");
        } finally {
            buffer.release();
        }
    }
}
