package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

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
        assertRoundTrip(helper, Arm.STREAM_CODEC, requested);
        assertRoundTrip(helper, Arm.STREAM_CODEC, requested.withShownTotal(12_345));
        assertRoundTrip(helper, Arm.STREAM_CODEC, new Arm(nonce, target, operation, -1));
        assertRefused(helper, () -> requested.withShownTotal(-2), "A shown total below none was taken");
        assertRefused(helper, () -> new Arm(nonce, target, operation, 3, List.of(), input).withShownTotal(5),
                "A quick-write slot was pinned for a price");

        var selection = new OverwriteQuotes.Selection(target, operation, input);
        assertRoundTrip(helper, OverwriteQuotes.Request.STREAM_CODEC,
                new OverwriteQuotes.Request(nonce, 3, List.of(selection, new OverwriteQuotes.Selection(target, operation))));
        assertRoundTrip(helper, OverwriteQuotes.Reply.STREAM_CODEC, new OverwriteQuotes.Reply(nonce, 3, List.of(
                new OverwriteQuotes.Quote(selection, Code.OK, 12_345),
                new OverwriteQuotes.Quote(selection, Code.CORPSE_PART_REQUIRED, -1, 9))));
        assertRefused(helper, () -> new OverwriteQuotes.Quote(selection, Code.OK, 12_345, 9),
                "A price named a refused change");
        helper.succeed();
    }

    private static <T> void assertRoundTrip(GameTestHelper helper, StreamCodec<? super FriendlyByteBuf, T> codec, T value) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, value);
            helper.assertValueEqual(codec.decode(buffer), value, "Item editor packet changed inputs");
            helper.assertValueEqual(buffer.readableBytes(), 0, "Item editor packet decoder left data unread");
        } finally {
            buffer.release();
        }
    }

    private static void assertRefused(GameTestHelper helper, Runnable packet, String message) {
        try {
            packet.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        helper.fail(message);
    }
}
