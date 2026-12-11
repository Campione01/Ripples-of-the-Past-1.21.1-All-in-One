package rotp.addons.twoh.overwrite;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.net.IndividualTimePayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndividualTimeLedgerGameTests {
    private IndividualTimeLedgerGameTests() {}

    @GameTest(template = "empty", batch = "twohIndividualTimeLedger")
    public static void individualTimeLedgerRestoresAndExpiresObjectRecords(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        Vec3 pos = helper.absoluteVec(new Vec3(1.5, 8.5, 1.5));
        var item = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(Items.STICK));
        item.setNoGravity(true);
        level.addFreshEntity(item);
        helper.assertValueEqual(IndividualTimeOverwrite.policy(author, author, 0), Code.WRONG_TARGET,
                "A player cannot write their own clock to zero");

        // Test the shared entity ledger without requiring the new core scheduler.
        helper.assertTrue(IndividualTimeOverwrite.writeState(author, item, 0, 140, 0, null),
                "Object state write did not enter the ledger");
        var record = IndividualTimeOverwrite.state(item);
        helper.assertTrue(record != null && Float.compare(IndividualTimeOverwrite.nominalRate(item), 0) == 0
                && OverwriteStates.authored(author).stream().anyMatch(row -> row.id().equals(record.id())),
                "Object record did not expose the zero rate and author index");
        assertWire(helper, IndividualTimePayload.active(item.getId(), item.getUUID(), 0, 0));
        helper.assertTrue(OverwriteStates.restore(level.getServer(), record.id()), "Object restore by ledger ID failed");
        assertCleared(helper, author, item);
        assertWire(helper, IndividualTimePayload.cleared(item.getId(), item.getUUID()));

        helper.assertTrue(IndividualTimeOverwrite.writeState(author, item, 0.5, 140, 3, null),
                "Timed object ledger state was refused");
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    assertCleared(helper, author, item);
                    item.discard();
                })
                .thenSucceed();
    }

    private static void assertCleared(GameTestHelper helper, TwohMockPlayer author, Entity target) {
        helper.assertTrue(IndividualTimeOverwrite.state(target) == null
                && Float.isNaN(IndividualTimeOverwrite.nominalRate(target))
                && OverwriteStates.authored(author).stream().noneMatch(row -> row.target().equals(target.getUUID())),
                "Object restore did not clear the rate and author index");
    }

    private static void assertWire(GameTestHelper helper, IndividualTimePayload payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            IndividualTimePayload.STREAM_CODEC.encode(buffer, payload);
            helper.assertValueEqual(IndividualTimePayload.STREAM_CODEC.decode(buffer), payload, "Individual clock wire state");
        } finally {
            buffer.release();
        }
    }
}
