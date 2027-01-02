package rotp.addons.twoh;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.BodyScaleOverwrite;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.PowerClass;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** An attribute has one record, whatever entry wrote it: what it replaces, what it costs and what an undo leaves. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAttributeRecordGameTests {
    private static final String BATCH = "twoh_attribute_records";
    private static final long SOULS = 100_000;

    private TwohAttributeRecordGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteThroughAnotherEntryReplacesTheOneThatStands(GameTestHelper helper) {
        var player = writer(helper);
        write(helper, player, player, "attr_set", Attributes.MAX_HEALTH, 26);
        write(helper, player, player, "attr/max_health", null, 20);
        near(helper, player.getMaxHealth(), 24, "20 % over a value of 26 on a natural 20");
        write(helper, player, player, "attr_percent", Attributes.MAX_HEALTH, 40);
        near(helper, player.getMaxHealth(), 28, "40 % over 20 %");
        helper.assertValueEqual(OverwriteStates.records(player).size(), 1, "Records on his health");
        undo(helper, player);
        near(helper, player.getMaxHealth(), 20, "His health after one undo");

        write(helper, player, player, "attr/scale", null, -50);
        var smaller = OverwriteStates.records(player).getFirst();
        write(helper, player, player, "attr_set", Attributes.SCALE, 2);
        near(helper, size(player), 2, "Twice his size over half of it");
        helper.assertTrue(!OverwriteStates.restore(player, smaller.id()), "The replaced size can still be undone");
        near(helper, size(player), 2, "His size after an undo of what does not stand any more");
        write(helper, player, player, "attr/scale", null, 50);
        near(helper, size(player), 1.5, "Half again as big over twice as big");
        undo(helper, player);
        near(helper, size(player), 1, "His own size");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theNextWriteCostsOnlyWhatIsLeftOfTheWay(GameTestHelper helper) {
        var player = writer(helper);
        // 50 souls for a quarter more of his natural health, 25 for a quarter less, through every entry.
        costs(helper, player, player, "attr_set", Attributes.MAX_HEALTH, 26, 60, "The first step");
        costs(helper, player, player, "attr/max_health", null, 50, 40, "The rest of the way");
        costs(helper, player, player, "attr_percent", Attributes.MAX_HEALTH, 10, 1, "Less than what stands");
        costs(helper, player, player, "attr/max_health", null, 50, 80, "All the way again");
        costs(helper, player, player, "attr/max_health", null, -20, 20, "The other way, on himself");
        near(helper, player.getMaxHealth(), 16, "His health in the end");
        undo(helper, player);
        near(helper, player.getMaxHealth(), 20, "His health after one undo");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteThatChangesNothingIsRefusedAndFree(GameTestHelper helper) {
        var player = writer(helper);
        refused(helper, player, "attr/movement_speed", null, 0, "0 % by its own entry");
        refused(helper, player, "attr_percent", Attributes.MOVEMENT_SPEED, 0, "0 % by percentage");
        refused(helper, player, "attr_set", Attributes.MAX_HEALTH, 20, "His natural health");
        helper.assertTrue(OverwriteStates.records(player).isEmpty(), "A write of nothing left a record");
        write(helper, player, player, "attr/max_health", null, 50);
        refused(helper, player, "attr/max_health", null, 50, "The same write again");
        refused(helper, player, "attr_set", Attributes.MAX_HEALTH, 30, "The same value by its number");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theNaturalValueIsAFreeUndoOfOnesOwnWrite(GameTestHelper helper) {
        var player = writer(helper);
        write(helper, player, player, "attr/max_health", null, 50);
        undone(helper, player, "attr_set", Attributes.MAX_HEALTH, 20, "By its number");
        near(helper, player.getMaxHealth(), 20, "His health");
        write(helper, player, player, "attr_set", Attributes.MAX_HEALTH, 26);
        undone(helper, player, "attr/max_health", null, 0, "By 0 % of its own entry");
        write(helper, player, player, "attr/movement_speed", null, 40);
        // Without us the game itself says 0.10000000149.
        undone(helper, player, "attr_set", Attributes.MOVEMENT_SPEED, 0.1, "His speed as he reads it");
        write(helper, player, player, "attr/movement_speed", null, 40);
        undone(helper, player, "attr_percent", Attributes.MOVEMENT_SPEED, 0, "By 0 %");
        write(helper, player, player, "attr/scale", null, -50);
        undone(helper, player, "attr_set", Attributes.SCALE, 1, "His size");
        near(helper, size(player), 1, "His size");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theNaturalValueOverSomebodyElsesWriteCostsWhatThatIsWorth(GameTestHelper helper) {
        var friend = writer(helper);
        var other = writer(helper);
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.COW, new BlockPos(2, 2, 2)));
        cow.setNoGravity(true);
        try {
            // It weighs sqrt(10 / 20); to make it stronger costs twice what taking that back does.
            costs(helper, friend, cow, "attr/max_health", null, 40, 57, "40 % more for the cow");
            costs(helper, other, cow, "attr_percent", Attributes.MAX_HEALTH, 0, 29, "All of it taken back by somebody else");
            helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "That left " + OverwriteStates.records(cow));
            near(helper, cow.getMaxHealth(), 10, "The cow's health");
            // It has no armor yet: the percentage waits for some.
            costs(helper, friend, cow, "attr/armor", null, 40, 57, "40 % of an armor to come");
            costs(helper, other, cow, "attr/armor", null, 0, 29, "That taken back by somebody else");
            plate(cow);
            costs(helper, friend, cow, "attr/armor", null, 40, 57, "Armor and toughness together");
            costs(helper, other, cow, "attr/armor", null, 0, 29, "Armor and toughness, undone once");
            helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "That left " + OverwriteStates.records(cow));
        } finally {
            cow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whereNoOneMayHarmAnotherOnesOwnWriteCanStillBeUndone(GameTestHelper helper) {
        var friend = writer(helper);
        var other = writer(helper);
        var target = writer(helper);
        var board = helper.getLevel().getScoreboard();
        var team = board.addPlayerTeam("twoh_attribute_records");
        try {
            team.setAllowFriendlyFire(false);
            for (var member : List.of(friend, other, target)) board.addPlayerToTeam(member.getScoreboardName(), team);
            write(helper, friend, target, "attr/max_health", null, 40);
            helper.assertValueEqual(status(other, target, "attr/max_health", null, 0), Code.PVP_OFF, "To take it from him");
            costs(helper, friend, target, "attr/max_health", null, 0, 0, "Its own writer takes it back");
            helper.assertTrue(OverwriteStates.records(target).isEmpty(), "That left " + OverwriteStates.records(target));
        } finally {
            board.removePlayerTeam(team);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_limit")
    public static void anUndoNeedsNoRoomInAnyList(GameTestHelper helper) {
        var friend = writer(helper);
        var other = writer(helper);
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.COW, new BlockPos(2, 2, 2)));
        cow.setNoGravity(true);
        plate(other);
        int before = TwohConfig.MAX_OVERWRITES_PER_AUTHOR.get();
        try {
            write(helper, friend, cow, "attr/max_health", null, 40);
            write(helper, other, other, "attr/armor", null, 50);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(1);
            helper.assertValueEqual(status(other, other, "attr/armor", null, 30), Code.OK, "Another write in place of his one");
            helper.assertValueEqual(status(other, other, "attr_set", Attributes.ARMOR, 12), Code.LIMIT_REACHED,
                    "A second one beside what is left of it");
            helper.assertValueEqual(status(other, cow, "attr/max_health", null, 20), Code.LIMIT_REACHED, "A second one elsewhere");
            costs(helper, other, cow, "attr/max_health", null, 0, 29, "To undo somebody else's");
            helper.assertTrue(OverwriteStates.records(cow).isEmpty(), "That left " + OverwriteStates.records(cow));
        } finally {
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(before);
            cow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatSomebodyElseWroteMustBeUndoneAtItsPrice(GameTestHelper helper) {
        var friend = writer(helper);
        var other = writer(helper);
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.COW, new BlockPos(2, 2, 2)));
        cow.setNoGravity(true);
        try {
            // A cow of 10 health weighs sqrt(10 / 20): 25 souls for a quarter less become 17.7, 50 for a quarter more 35.4.
            costs(helper, friend, cow, "attr/max_health", null, 40, 57, "40 % more for the cow");
            var health = Objects.requireNonNull(OverwriteDefinitions.current().operation(id("attr/max_health")));
            helper.assertTrue(!LivingOverwriteHandlers.beneficial(other, cow, health, "", 10)
                    && LivingOverwriteHandlers.beneficial(other, cow, health, "", 50), "10 % in place of 40 % must count as harm");
            helper.assertValueEqual(price(other, cow, "attr/max_health", null, 50), 15L, "The same way further, by somebody else");
            helper.assertValueEqual(price(friend, cow, "attr/max_health", null, 10), 1L, "Its own writer takes back what he gave");
            helper.assertValueEqual(price(other, cow, "attr/max_health", null, 10), 22L, "Somebody else takes 30 % away");
            costs(helper, other, cow, "attr/max_health", null, -20, 43, "And turns it round, 60 % in all");
            helper.assertTrue(OverwriteStates.records(cow).size() == 1
                            && OverwriteStates.records(cow).getFirst().author().equals(other.getUUID()),
                    "The cow's health has more than one writer");
            near(helper, cow.getMaxHealth(), 8, "The cow's health");
        } finally {
            cow.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBodyMadeWeakFirstIsNotCheaper(GameTestHelper helper) {
        var player = writer(helper);
        var pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
        pig.setNoGravity(true);
        try {
            long before = price(player, pig, "attr/movement_speed", null, -40);
            write(helper, player, pig, "attr/max_health", null, -20);
            helper.assertValueEqual(price(player, pig, "attr/movement_speed", null, -40), before, "Its speed, once it is weaker");
        } finally {
            pig.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyEntryReachesTheSameLimit(GameTestHelper helper) {
        var player = writer(helper);
        for (var parts : List.of(Set.<ResourceLocation>of(), CorpsePower.allPartIds())) {
            TwohBodyScaleGameTests.hold(player, parts);
            double limit = TwohCorpseLimits.limitsFor(player, id("attr/max_health")).number("max", 100);
            write(helper, player, player, "attr/max_health", null, limit);
            double most = player.getMaxHealth();
            undo(helper, player);
            write(helper, player, player, "attr_percent", Attributes.MAX_HEALTH, 1000);
            near(helper, player.getMaxHealth(), most, "By percentage, with " + parts.size() + " parts");
            write(helper, player, player, "attr_percent", Attributes.MAX_HEALTH, 5);
            write(helper, player, player, "attr_set", Attributes.MAX_HEALTH, 1000);
            near(helper, player.getMaxHealth(), most, "By value, over another write, with " + parts.size() + " parts");
            undo(helper, player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anEntryForTwoAttributesIsOneRecordAndOneUndo(GameTestHelper helper) {
        var player = writer(helper);
        plate(player);
        costs(helper, player, player, "attr/armor", null, 30, 60, "Both by the one entry");
        armor(helper, player, 13, 13);
        costs(helper, player, player, "attr/armor", null, 50, 40, "Both further");
        helper.assertValueEqual(rows(helper, player), List.of("rotp_twoh:attr/armor"), "What the page lists");
        undo(helper, player);
        armor(helper, player, 10, 10);

        write(helper, player, player, "attr/armor", null, 50);
        costs(helper, player, player, "attr_set", Attributes.ARMOR, 12, 1, "Only the armor, and less of it");
        armor(helper, player, 12, 15);
        helper.assertValueEqual(rows(helper, player), List.of("rotp_twoh:attr_percent", "rotp_twoh:attr_set"),
                "What the page lists of the toughness that stayed and of the armor");
        write(helper, player, player, "attr/armor", null, 40);
        armor(helper, player, 14, 14);
        helper.assertValueEqual(OverwriteStates.records(player).size(), 1, "Records once both are written again");

        costs(helper, player, player, "attr_percent", Attributes.ARMOR, 0, 0, "Only the armor taken back");
        armor(helper, player, 10, 14);
        costs(helper, player, player, "attr/armor", null, 0, 0, "And what is left");
        armor(helper, player, 10, 10);
        helper.assertTrue(OverwriteStates.records(player).isEmpty(), "That left " + OverwriteStates.records(player));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void healthAboveTheNaturalMaximumStaysWhenTheBeingIsLoaded(GameTestHelper helper) {
        var player = writer(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 2, 2));
        var loaded = Objects.requireNonNull(EntityType.COW.create(helper.getLevel()));
        try {
            write(helper, player, cow, "attr/max_health", null, 50);
            cow.setHealth(14);
            var saved = cow.saveWithoutId(new CompoundTag());
            cow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            loaded.load(saved);
            helper.assertTrue(helper.getLevel().addFreshEntity(loaded), "The cow did not come back");
            near(helper, loaded.getHealth(), 14, "The loaded cow's health");
            near(helper, loaded.getMaxHealth(), 15, "The most it can have");
        } finally {
            cow.discard();
            loaded.discard();
        }

        write(helper, player, player, "attr/max_health", null, 50);
        player.setHealth(28);
        var returned = new TwohMockPlayer(helper);
        returned.restoreFrom(player, true);
        near(helper, returned.getHealth(), 28, "His health on the way back from the End");
        helper.succeed();
    }

    /** A rewind may put a living body back in its place, with its records of then. King Crimson's tells nobody of it. */
    @GameTest(template = "empty", batch = BATCH + "_put_back")
    public static void aBodyPutBackHasTheWritesOfThatMomentAlone(GameTestHelper helper) {
        aBodyIsPutBack(helper, target -> EventHooks.fireEntityTickPre(target));
    }

    @GameTest(template = "empty", batch = BATCH + "_rewound")
    public static void aBodyOfARewoundRegionHasTheWritesOfThatMomentAlone(GameTestHelper helper) {
        aBodyIsPutBack(helper, target -> RewindAppliedEvent.post(null, helper.getLevel(), helper.getLevel().getGameTime(),
                target.getBoundingBox().inflate(1), id("gametest_region")));
    }

    private static void aBodyIsPutBack(GameTestHelper helper, Consumer<LivingEntity> afterwards) {
        var player = writer(helper);
        var cow = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.COW, new BlockPos(2, 2, 2)));
        cow.setNoGravity(true);
        try {
            for (LivingEntity target : List.of(cow, player)) {
                String who = target == player ? "The writer's " : "The cow's ";
                double health = target.getMaxHealth();
                double speed = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
                var unwritten = EntityStateRestore.capture(target);
                write(helper, player, target, "attr/max_health", null, 50);
                write(helper, player, target, "attr/scale", null, -50);
                write(helper, player, target, "attr/movement_speed", null, 40);
                EntityStateRestore.restore(target, unwritten, ProofItems.STAY);
                afterwards.accept(target);
                helper.assertTrue(OverwriteStates.records(target).isEmpty() && OverwriteStates.authored(player).isEmpty(),
                        who + "writes of since are still listed: " + OverwriteStates.authored(player));
                near(helper, target.getMaxHealth(), health, who + "health before the writes");
                near(helper, target.getAttributeValue(Attributes.MOVEMENT_SPEED), speed, who + "speed before the writes");
                near(helper, size(target), 1, who + "size before the writes");

                write(helper, player, target, "attr/movement_speed", null, 40);
                double quick = target.getAttributeValue(Attributes.MOVEMENT_SPEED);
                helper.assertTrue(quick > speed * 1.1, who + "speed did not change by the write: " + quick);
                var written = EntityStateRestore.capture(target);
                helper.assertTrue(OverwriteStates.restore(target, OverwriteStates.records(target).getFirst().id()),
                        who + "write could not be undone");
                EntityStateRestore.restore(target, written, ProofItems.STAY);
                afterwards.accept(target);
                near(helper, target.getAttributeValue(Attributes.MOVEMENT_SPEED), quick, who + "speed under the write");
                helper.assertValueEqual(OverwriteStates.authored(player).size(), 1, who + "write in the writer's list");
                helper.assertTrue(OverwriteStates.restore(target, OverwriteStates.records(target).getFirst().id()),
                        who + "write could not be undone once it was back");
                near(helper, target.getAttributeValue(Attributes.MOVEMENT_SPEED), speed, who + "speed in the end");
            }
        } finally {
            cow.discard();
        }
        helper.succeed();
    }

    /** Ten armor and ten toughness that nobody overwrote. */
    private static void plate(LivingEntity target) {
        for (var attribute : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
            Objects.requireNonNull(target.getAttribute(attribute))
                    .addTransientModifier(new AttributeModifier(id("test_plate"), 10, Operation.ADD_VALUE));
        }
    }

    private static void armor(GameTestHelper helper, LivingEntity target, double armor, double toughness) {
        near(helper, target.getAttributeValue(Attributes.ARMOR), armor, "Armor");
        near(helper, target.getAttributeValue(Attributes.ARMOR_TOUGHNESS), toughness, "Toughness");
    }

    private static List<String> rows(GameTestHelper helper, TwohMockPlayer player) {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "Could not open the page");
        try {
            var state = TwohOverwriteRuntime.state(player);
            return state.session.open(player, state).self().snapshot().states().stream()
                    .map(row -> row.operation().toString()).sorted().toList();
        } finally {
            TwohOverwriteRuntime.clear(player);
        }
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
        player.setNoGravity(true);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(stand);
        helper.assertTrue(stand.summon(player, power), "Could not summon the Stand");
        TwohSoulEnergy.set(player, SOULS);
        return player;
    }

    private static TwohOverwriteOrder order(At at, String operation, Holder<Attribute> attribute, double magnitude) {
        return new TwohOverwriteOrder(id(operation), at.mode(), magnitude, "",
                attribute == null ? "" : attribute.unwrapKey().orElseThrow().location().toString(), false, null);
    }

    private record At(TargetMode mode, TwohOverwriteRuntime.Bound bound, TargetRef ref) {
        static At of(TwohMockPlayer writer, LivingEntity target) {
            boolean self = target == writer;
            var kind = self ? TargetKind.SELF : TargetKind.CROSSHAIR;
            return new At(self ? TargetMode.SELF : TargetMode.CROSSHAIR,
                    new TwohOverwriteRuntime.Bound(kind, self ? null : target.getUUID(), false), new TargetRef(kind, -1));
        }
    }

    private static ChargeResult request(TwohMockPlayer writer, LivingEntity target, String operation,
            Holder<Attribute> attribute, double magnitude) {
        var at = At.of(writer, target);
        return TwohOverwriteWrites.write(writer, at.bound(), at.ref(), order(at, operation, attribute, magnitude));
    }

    private static long price(TwohMockPlayer writer, LivingEntity target, String operation, Holder<Attribute> attribute,
            double magnitude) {
        var at = At.of(writer, target);
        return TwohOverwriteChecks.check(writer, at.bound(), order(at, operation, attribute, magnitude)).cost();
    }

    private static Code status(TwohMockPlayer writer, LivingEntity target, String operation, Holder<Attribute> attribute,
            double magnitude) {
        var at = At.of(writer, target);
        return TwohOverwriteChecks.check(writer, at.bound(), order(at, operation, attribute, magnitude)).code();
    }

    private static void write(GameTestHelper helper, TwohMockPlayer writer, LivingEntity target, String operation,
            Holder<Attribute> attribute, double magnitude) {
        var result = request(writer, target, operation, attribute, magnitude);
        helper.assertTrue(result.code() == ResultCode.SUCCESS || result.code() == ResultCode.CLAMPED,
                operation + " " + magnitude + " ended as " + result);
    }

    private static void costs(GameTestHelper helper, TwohMockPlayer writer, LivingEntity target, String operation,
            Holder<Attribute> attribute, double magnitude, long souls, String what) {
        TwohSoulEnergy.set(writer, SOULS);
        long quoted = price(writer, target, operation, attribute, magnitude);
        write(helper, writer, target, operation, attribute, magnitude);
        helper.assertTrue(quoted == souls && TwohSoulEnergy.get(writer) == SOULS - souls,
                what + " was quoted at " + quoted + " and cost " + (SOULS - TwohSoulEnergy.get(writer)) + ", not " + souls);
    }

    private static void refused(GameTestHelper helper, TwohMockPlayer player, String operation, Holder<Attribute> attribute,
            double magnitude, String what) {
        TwohSoulEnergy.set(player, SOULS);
        var records = OverwriteStates.records(player);
        var result = request(player, player, operation, attribute, magnitude);
        helper.assertTrue(result.code() == ResultCode.ALREADY_EXISTS && TwohSoulEnergy.get(player) == SOULS
                && OverwriteStates.records(player).equals(records) && price(player, player, operation, attribute, magnitude) == 0,
                what + " ended as " + result + " for " + (SOULS - TwohSoulEnergy.get(player)) + " souls");
    }

    private static void undone(GameTestHelper helper, TwohMockPlayer player, String operation, Holder<Attribute> attribute,
            double magnitude, String what) {
        costs(helper, player, player, operation, attribute, magnitude, 0, what);
        helper.assertTrue(OverwriteStates.records(player).isEmpty(), what + " left " + OverwriteStates.records(player));
    }

    /** Undoes the one record that must stand. */
    private static void undo(GameTestHelper helper, TwohMockPlayer player) {
        var records = OverwriteStates.records(player);
        helper.assertTrue(records.size() == 1 && OverwriteStates.restore(player, records.getFirst().id())
                && OverwriteStates.records(player).isEmpty(), "One undo does not clear " + records);
    }

    private static double size(LivingEntity target) {
        return target.getAttributeValue(Attributes.SCALE) * BodyScaleOverwrite.inscribed(target);
    }

    private static void near(GameTestHelper helper, double value, double expected, String what) {
        helper.assertTrue(Math.abs(value - expected) < 1.0E-4, what + " is " + value + ", not " + expected);
    }
}
