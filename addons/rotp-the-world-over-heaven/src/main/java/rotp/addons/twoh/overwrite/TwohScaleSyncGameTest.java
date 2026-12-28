package rotp.addons.twoh.overwrite;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.core.api.stand.StandUserSize;
import virtuoel.pehkui.api.ScaleTypes;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohScaleSyncGameTest {
    private TwohScaleSyncGameTest() {}

    @GameTest(template = "empty", batch = "twoh_size_sync")
    public static void sizeOwnershipAndExpirySurviveTheTrackingCodec(GameTestHelper helper) {
        var user = new TwohMockPlayer(helper);
        var writer = new TwohMockPlayer(helper);
        var size = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("attr/scale"));
        ScaleTypes.BASE.getScaleData(user).setScale(0.5F);
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            helper.assertTrue(LivingOverwriteHandlers.apply(writer, user, size, "", -50, null, 0),
                    "Could not apply a foreign size write");
        } finally {
            server.setPvpAllowed(pvp);
        }
        var first = OverwriteStates.records(user).getFirst();
        checkView(helper, user, new TwohScaleContributor.Write(size.id(), false, 0));
        helper.assertValueEqual(StandUserSize.of(user).statScale(), 0.25F, "Foreign shrink");
        // Replace the very same magnitude. The tracker needs the new author even though Pehkui did not change.
        helper.assertTrue(OverwriteStates.write(user, user, size.id(), size.handler(), "", -50, 0,
                false, first.modifiers(), 2, 0), "Could not install a timed self write");
        checkView(helper, user, new TwohScaleContributor.Write(size.id(), true, OverwriteStates.gameTime(helper.getLevel()) + 2));
        helper.assertValueEqual(StandUserSize.of(user).statScale(), 0.5F, "Timed self shrink");
        helper.assertTrue(!StandUserSize.stepTowardNaturalSize(user, 0.005F), "Timed write did not lock recovery");
        // This untracked mock receives no entity ticks. Sample the expiry boundary before ledger cleanup.
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(!OverwriteStates.records(user).isEmpty(), "The timer fixture already tore down the write");
            helper.assertValueEqual(StandUserSize.of(user).statScale(), 0.25F, "Expired self exemption");
            helper.assertTrue(StandUserSize.stepTowardNaturalSize(user, 0.005F), "Expired recovery lock");
            OverwriteStates.expireTimedStates(user);
            helper.assertTrue(OverwriteStates.records(user).isEmpty() && !user.hasData(OverwriteStates.SCALE_WRITES),
                    "Expiry left an overwrite or its tracking view attached");
            helper.succeed();
        });
    }

    private static void checkView(GameTestHelper helper, TwohMockPlayer user, TwohScaleContributor.Write expected) {
        var buffer = Unpooled.buffer();
        try {
            var writes = user.getExistingData(OverwriteStates.SCALE_WRITES).orElseThrow();
            TwohScaleContributor.WRITES_CODEC.encode(buffer, writes);
            var received = TwohScaleContributor.WRITES_CODEC.decode(buffer);
            helper.assertTrue(!buffer.isReadable() && received.equals(List.of(expected)), "Tracking view " + received);
        } finally {
            buffer.release();
        }
    }
}
