package rotp.addons.twoh.overwrite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohCreatureTestFixtures;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohOnlinePlayer;
import rotp.addons.twoh.net.IndividualTimePayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.gametest.GameTestChunkSending;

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

    /** King Crimson's pull-back goes by EntityStateRestore and tells nobody; a rewound region posts its event. */
    @GameTest(template = "empty", batch = "twohIndividualTimePutBack")
    public static void whoeverSeesABodyPutBackIsToldTheRateOfThatMoment(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var watcher = new TwohOnlinePlayer(helper, new BlockPos(1, 2, 1));
        var level = helper.getLevel();
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 2, 2)));
        cow.setNoGravity(true);
        Vec3 pos = helper.absoluteVec(new Vec3(3.5, 2.5, 3.5));
        var item = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(Items.STICK), 0, 0, 0);
        item.setNoGravity(true);
        item.setNeverPickUp();
        level.addFreshEntity(item);
        List<Entity> bodies = List.of(cow, item);
        Map<Entity, EntityStateRestore.Snapshot> then = new HashMap<>();
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    level.getChunkSource().move(watcher.player());
                    GameTestChunkSending.markSentAround(watcher.player());
                    level.getChunkSource().move(watcher.player());
                    for (Entity body : bodies) {
                        GameTestChunkSending.assertTracks(helper, watcher.player(), body, body.toString());
                        then.put(body, EntityStateRestore.capture(body));
                        helper.assertTrue(IndividualTimeOverwrite.writeState(author, body, 0.5, 140, 0, null),
                                "Setup: the rate of " + body + " was not written");
                    }
                    var told = watcher.drain(IndividualTimePayload.class);
                    bodies.forEach(body -> helper.assertValueEqual(lastRate(told, body), 0.5F, "Setup: the told rate of " + body));
                    bodies.forEach(body -> EntityStateRestore.restore(body, then.get(body), ProofItems.STAY));
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    var told = watcher.drain(IndividualTimePayload.class);
                    for (Entity body : bodies) {
                        assertCleared(helper, author, body);
                        helper.assertValueEqual(lastRate(told, body), 1F, "The told rate of " + body + " put back to before the write");
                        helper.assertTrue(IndividualTimeOverwrite.writeState(author, body, 0.5, 140, 0, null),
                                "Setup: the rate of " + body + " was not written again");
                        then.put(body, EntityStateRestore.capture(body));
                        helper.assertTrue(OverwriteStates.restore(body, IndividualTimeOverwrite.state(body).id()),
                                "Setup: the write on " + body + " was not undone");
                        helper.assertValueEqual(lastRate(watcher.drain(IndividualTimePayload.class), body), 1F,
                                "Setup: the told rate of " + body + " after the undoing");
                        EntityStateRestore.restore(body, then.get(body), ProofItems.STAY);
                    }
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    var told = watcher.drain(IndividualTimePayload.class);
                    for (Entity body : bodies) {
                        helper.assertValueEqual(lastRate(told, body), 0.5F, "The told rate of " + body + " put back to under the write");
                        helper.assertTrue(OverwriteStates.authored(author).stream().anyMatch(row -> row.target().equals(body.getUUID())),
                                "The write on " + body + " is not in its author's list again");
                        helper.assertTrue(OverwriteStates.restore(body, IndividualTimeOverwrite.state(body).id()),
                                "Setup: the write on " + body + " was not undone at last");
                        var before = EntityStateRestore.capture(body);
                        helper.assertTrue(IndividualTimeOverwrite.writeState(author, body, 0.5, 140, 0, null),
                                "Setup: the rate of " + body + " was not written for the region");
                        EntityStateRestore.restore(body, before, ProofItems.STAY);
                        watcher.drain(IndividualTimePayload.class);
                        RewindAppliedEvent.post(null, level, level.getGameTime(), body.getBoundingBox().inflate(1),
                                TheWorldOverHeavenAddon.id("gametest_region"));
                        helper.assertValueEqual(lastRate(watcher.drain(IndividualTimePayload.class), body), 1F,
                                "The told rate of " + body + " in a rewound region");
                        body.discard();
                    }
                })
                .thenSucceed();
    }

    /** The rate the last of these packets leaves the body with on a client; NaN if none was about it. */
    private static float lastRate(List<IndividualTimePayload> told, Entity body) {
        float rate = Float.NaN;
        for (IndividualTimePayload payload : told) {
            if (payload.entityId() == body.getId()) rate = payload.active() ? payload.nominalRate() : 1;
        }
        return rate;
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
