package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.InitialMarkFxPayload;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * The first-mark cracks play only when a touch or hit applies a new mark: not when a mark is refreshed, when the
 * marked body dies, or when a revived or converted body takes back the mark it had (OverwriteMarks.carry). Each event
 * carries a seed of its own, the same for everyone who sees it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFirstMarkFxGameTests {
    private TwohFirstMarkFxGameTests() {}

    @GameTest(template = "empty", batch = "twoh_first_mark")
    public static void reviveCarriesTheMarkWithoutPlayingTheCracksAgain(GameTestHelper helper) {
        var author = new Recipient(helper);
        var observer = new Recipient(helper);
        summon(helper, author.player);
        var level = helper.getLevel();
        var records = ReviveRecords.get(level.getServer());
        var heart = Set.of(TwohCorpseLimits.part("heart"));
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        var identity = zombie.getUUID();
        try {
            track(helper, author.player, zombie);
            track(helper, observer.player, zombie);
            var hit = zombie.getBoundingBox().getCenter();
            helper.assertTrue(OverwriteMarks.contact(author.player, zombie, hit), "The touch did not mark the zombie");
            helper.assertValueEqual(author.marks(), 1, "first touch: cracks sent to the author");
            helper.assertValueEqual(observer.marks(), 1, "first touch: cracks sent to the watcher");

            TwohCorpsePartIdsGameTests.publishHeldParts(author.player, heart);
            helper.assertValueEqual(ReviveService.registerRevive(author.player, zombie), ReviveService.Check.OK,
                    "Could not register the zombie for Revive");
            zombie.kill();
            helper.assertTrue(!records.deadFor(author.player.getUUID()).isEmpty(), "The zombie's death was not recorded");
            var row = records.deadFor(author.player.getUUID()).getFirst();
            zombie.discard();
            helper.assertValueEqual(author.marks() + observer.marks(), 2, "the kill must not play the cracks");

            helper.assertValueEqual(ReviveService.restore(author.player, row), ReviveService.Check.OK,
                    "Revive was refused");
            helper.assertTrue(level.getEntity(identity) instanceof LivingEntity revived
                    && OverwriteMarks.hasMark(author.player, revived), "The revived body did not take the caster's mark back");
            helper.assertValueEqual(author.marks(), 1, "the revive must not play the cracks for the caster");
            helper.assertValueEqual(observer.marks(), 1, "the revive must not play the cracks for a watcher");
        } finally {
            TwohCorpsePartIdsGameTests.publishHeldParts(author.player, Set.of());
            OverwriteMarks.forget(author.player, identity);
            if (level.getEntity(identity) instanceof LivingEntity body) {
                body.discard();
            }
            records.dropDeadForIdentity(identity);
            zombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_first_mark")
    public static void carriedOrRefreshedMarksStaySilentAndANewTouchPlays(GameTestHelper helper) {
        var author = new Recipient(helper);
        summon(helper, author.player);
        var carried = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var fresh = helper.spawn(EntityType.COW, new BlockPos(4, 1, 2));
        try {
            track(helper, author.player, carried);
            track(helper, author.player, fresh);
            helper.assertTrue(OverwriteMarks.carry(author.player, carried)
                    && OverwriteMarks.hasMark(author.player, carried), "carry did not mark the cow");
            helper.assertValueEqual(author.marks(), 0, "a carried mark must not play the cracks");
            helper.assertTrue(OverwriteMarks.contact(author.player, carried, carried.getBoundingBox().getCenter()),
                    "Could not touch the carried cow");
            helper.assertValueEqual(author.marks(), 0, "touching an existing mark must not play the cracks");
            var hit = fresh.getBoundingBox().getCenter();
            helper.assertTrue(OverwriteMarks.contact(author.player, fresh, hit), "Could not touch the other cow");
            var sent = author.payloads();
            helper.assertValueEqual(sent, List.of(new InitialMarkFxPayload(author.player.getId(), fresh.getId(), hit,
                    sent.isEmpty() ? 0L : sent.getFirst().seed())), "a new mark plays the cracks once at the touch");
        } finally {
            OverwriteMarks.forget(author.player, carried.getUUID());
            OverwriteMarks.forget(author.player, fresh.getUUID());
            carried.discard();
            fresh.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_first_mark")
    public static void eachFirstMarkSendsItsOwnSeedToEveryViewer(GameTestHelper helper) {
        var author = new Recipient(helper);
        var observer = new Recipient(helper);
        summon(helper, author.player);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        try {
            track(helper, author.player, cow);
            track(helper, observer.player, cow);
            var hit = cow.getBoundingBox().getCenter();
            var seeds = new HashSet<Long>();
            for (int event = 1; event <= 3; event++) {
                // the same target touched at the same point again once its mark is gone: a new first mark each time
                helper.assertTrue(OverwriteMarks.contact(author.player, cow, hit), "touch " + event + " did not mark the cow");
                var mine = author.payloads();
                helper.assertTrue(mine.size() == event && mine.equals(observer.payloads()),
                        "event " + event + ": the caster and the watcher must get the same one payload, seed and all");
                var sent = mine.getLast();
                helper.assertTrue(sent.targetEntityId() == cow.getId() && sent.hitPosition().equals(hit),
                        "event " + event + ": the payload must name the cow and the touch");
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                InitialMarkFxPayload.STREAM_CODEC.encode(buffer, sent);
                helper.assertValueEqual(InitialMarkFxPayload.STREAM_CODEC.decode(buffer), sent,
                        "event " + event + ": the payload after the wire");
                seeds.add(sent.seed());
                OverwriteMarks.forget(author.player, cow.getUUID());
            }
            helper.assertValueEqual(seeds.size(), 3, "distinct seeds of three events on the same target and point");
        } finally {
            OverwriteMarks.forget(author.player, cow.getUUID());
            cow.discard();
        }
        helper.succeed();
    }

    private static void summon(GameTestHelper helper, ServerPlayer author) {
        var level = helper.getLevel();
        level.addNewPlayer(author);
        TwohTestIsolation.of(helper).guard(author);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(author);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                && stand.summon(author, power), "The fixture could not summon The World Over Heaven");
    }

    private static void track(GameTestHelper helper, ServerPlayer watcher, Entity target) {
        var chunkMap = helper.getLevel().getChunkSource().chunkMap;
        var tracked = chunkMap.entityMap.get(target.getId());
        helper.assertTrue(tracked != null, "The fixture target must be registered with the native entity tracker");
        var chunk = target.chunkPosition();
        watcher.setChunkTrackingView(ChunkTrackingView.of(chunk, 2));
        watcher.connection.chunkSender.dropChunk(watcher, chunk);
        tracked.updatePlayer(watcher);
        helper.assertTrue(chunkMap.getPlayersWatching(target).contains(watcher),
                "The native entity tracker did not pair the fixture watcher with the target");
    }

    private static final class Recipient {
        private final TwohMockPlayer player;
        private final List<InitialMarkFxPayload> marks = new ArrayList<>();

        private Recipient(GameTestHelper helper) {
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof InitialMarkFxPayload mark) {
                    marks.add(mark);
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
        }

        private int marks() {
            return marks.size();
        }

        private List<InitialMarkFxPayload> payloads() {
            return List.copyOf(marks);
        }
    }
}
