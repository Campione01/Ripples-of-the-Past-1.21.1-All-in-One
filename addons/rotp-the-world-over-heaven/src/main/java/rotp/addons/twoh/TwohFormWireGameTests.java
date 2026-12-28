package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.FormResult;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;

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

    @GameTest(template = "empty")
    public static void whatHeAsksOfAFormStaysWithIt(GameTestHelper helper) {
        var portal = new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.NETHER_PORTAL), 1,
                new FormAnswers(90, true, false, true));
        var order = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("form")), TargetMode.SELF, 0, 0, -1,
                false, portal, -1);
        var asked = new OverwriteQuotes.Request(SessionNonce.from(UUID.randomUUID()), 1,
                List.of(new OverwriteQuotes.Selection(new TargetRef(TargetKind.SELF, -1), order)));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OverwriteQuotes.Request.STREAM_CODEC.encode(buf, asked);
            helper.assertValueEqual(OverwriteQuotes.Request.STREAM_CODEC.decode(buf), asked, "What the server is asked to price");
        } finally {
            buf.release();
        }
        var player = new TwohMockPlayer(helper);
        TwohOverwriteOrder.store(player, TwohOverwriteOrder.fromWire(order, null), 3);
        helper.assertValueEqual(TwohOverwriteOrder.preset(player, 3).resultRef(), portal, "What a slot of the quick wheel keeps");
        helper.succeed();
    }

    /** What takes his own body from him he cannot do to himself: as a block he walks. */
    @GameTest(template = "empty")
    public static void heCannotMakeHimselfABlockThatStands(GameTestHelper helper) {
        var scene = new TwohPageAnswersGameTests.Scene(helper);
        var order = scene.form(TargetMode.SELF, FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.STONE), 1);
        helper.assertValueEqual(scene.refused(scene.open(), new TargetRef(TargetKind.SELF, -1), order).code(), ResultCode.WRONG_TARGET,
                "Himself as a stone that stands there");
        helper.assertTrue(ConversionService.recordsFor(scene.player).isEmpty(), "He became something");
        helper.succeed();
    }
}
