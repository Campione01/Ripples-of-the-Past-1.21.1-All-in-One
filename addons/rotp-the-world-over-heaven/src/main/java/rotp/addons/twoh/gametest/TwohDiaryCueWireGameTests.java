package rotp.addons.twoh.gametest;

import java.util.List;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.DiaryCuePayload;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDiaryCueWireGameTests {
    private TwohDiaryCueWireGameTests() {}

    @GameTest(template = "empty")
    public static void diaryCueWirePreservesThePathAndOrderedNotes(GameTestHelper helper) {
        var expected = List.of(new DiaryCuePayload(0, List.of(3, 5, 6)),
                new DiaryCuePayload(1, List.of(7, 8, 9, 10)));
        for (var payload : expected) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                DiaryCuePayload.STREAM_CODEC.encode(buffer, payload);
                helper.assertValueEqual((int) buffer.getUnsignedByte(0), payload.path(), "Path uses the first wire byte");
                helper.assertValueEqual(DiaryCuePayload.STREAM_CODEC.decode(buffer), payload, "Diary cue round-trip");
                helper.assertTrue(!buffer.isReadable(), "Diary cue left trailing bytes");
            } finally {
                buffer.release();
            }
        }
        rejects(helper, 2, 1, 2);
        rejects(helper, 0, 0);
        rejects(helper, 1, 5, 1, 2, 3, 4, 5);
        rejects(helper, 0, 1, 0);
        rejects(helper, 1, 1, 11);
        helper.succeed();
    }

    private static void rejects(GameTestHelper helper, int... bytes) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int value : bytes) {
                buffer.writeByte(value);
            }
            DiaryCuePayload.STREAM_CODEC.decode(buffer);
            helper.fail("Decoded an out-of-range diary cue");
        } catch (DecoderException expected) {
            // Invalid cues must be rejected before they reach the client hook.
        } finally {
            buffer.release();
        }
    }
}
