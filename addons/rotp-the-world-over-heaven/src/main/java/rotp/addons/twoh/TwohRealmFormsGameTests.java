package rotp.addons.twoh;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.EndProcess;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What he writes on beings and makes of them, and beings of things, in his own Dark Dimension costs a tenth and ends with it, unless he
 * wants it to last.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmFormsGameTests {
    /** Each test alone: its scene sets server rules. */
    private static final String BATCH = "twoh_realm_forms";
    private static final TwohOverwriteRuntime.Bound HIMSELF = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);

    private TwohRealmFormsGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_beings")
    public static void beingsAreThemselvesAgainAtTheCloseWhereverTheirThingsAre(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var standing = arena.being(EntityType.COW, 3);
        var carried = arena.being(EntityType.COW, 6);
        long block = arena.price(standing, FormKind.BLOCK, "gold_block", false);
        long stick = arena.price(standing, FormKind.ITEM, "stick", false);
        long blockForGood = arena.price(standing, FormKind.BLOCK, "gold_block", true);
        long stickForGood = arena.price(standing, FormKind.ITEM, "stick", true);
        // Every price is rounded up. A stick alone is worth hardly anything: most of its price is the life.
        helper.assertTrue(blockForGood > stickForGood && stickForGood > 20 && block == (blockForGood + 9) / 10 && stick == (stickForGood + 9) / 10,
                "Not a tenth of all, the life with it: " + block + " and " + stick + " instead of " + blockForGood + " and " + stickForGood);

        long souls = TwohSoulEnergy.get(arena.author());
        var cell = standing.blockPosition();
        arena.write(standing, into(TargetMode.CROSSHAIR, FormKind.BLOCK, "gold_block", false));
        helper.assertTrue(TwohSoulEnergy.get(arena.author()) == souls - block && arena.realm.getBlockState(cell).is(Blocks.GOLD_BLOCK),
                "He paid " + (souls - TwohSoulEnergy.get(arena.author())) + " for " + arena.realm.getBlockState(cell));
        arena.write(carried, into(TargetMode.CROSSHAIR, FormKind.ITEM, "stick", false));
        var drop = arena.around(ItemEntity.class).getFirst();
        drop.setNoPickUpDelay();
        drop.playerTouch(arena.author());
        helper.assertTrue(drop.isRemoved() && arena.author().getInventory().countItem(Items.STICK) == 1, "He has not picked up the stick");

        arena.closed(() -> {
            arena.assertBack(standing);
            arena.assertBack(carried);
            helper.assertTrue(arena.author().getInventory().countItem(Items.STICK) == 0, "The stick is still in his bag");
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_broken")
    public static void aBeingBrokenInTheArenaLeavesNoBlockAndIsRevivedAsItself(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var lasting = arena.being(EntityType.PIG, 3);
        var bound = arena.being(EntityType.PIG, 6);
        helper.assertTrue(OverwriteMarks.contact(author, bound) && ReviveService.registerRevive(author, bound) == ReviveService.Check.OK,
                "Could not register the pig for revival");
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        for (var pig : List.of(lasting, bound)) {
            var cell = pig.blockPosition();
            arena.write(pig, into(TargetMode.CROSSHAIR, FormKind.BLOCK, "gold_block", pig == lasting));
            helper.assertTrue(author.gameMode.destroyBlock(cell) && arena.realm.isEmptyBlock(cell), "He could not mine the gold");
            var gold = arena.around(ItemEntity.class).stream().filter(drop -> drop.getItem().is(Items.GOLD_BLOCK)).toList();
            helper.assertTrue(gold.size() == (pig == lasting ? 1 : 0), "Of the block that " + (pig == lasting ? "lasts" : "ends with the arena")
                    + " there is " + gold);
            gold.forEach(Entity::discard);
        }

        arena.closed(() -> {
            var row = ReviveRecords.get(arena.server).deadFor(author.getUUID()).stream()
                    .filter(dead -> dead.identity().equals(bound.getUUID())).findFirst().orElseThrow();
            helper.assertValueEqual(ReviveService.restore(author, row), ReviveService.Check.OK, "The revival at home");
        }).thenExecuteAfter(45, () -> {
            helper.assertTrue(arena.level.getEntity(bound.getUUID()) instanceof Pig pig && pig.isAlive(), "The revived pig is gone or a block");
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_lasting")
    public static void whatABeingWasForGoodBeforeGoesHomeAsThat(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var cow = arena.being(EntityType.COW, 3);
        arena.write(cow, into(TargetMode.CROSSHAIR, FormKind.ENTITY, "armor_stand", true));
        var stand = arena.around(ArmorStand.class).getFirst();
        arena.write(arena.lockOn(stand), into(TargetMode.CROSSHAIR, FormKind.ENTITY, "pig", false));
        helper.assertTrue(stand.isRemoved() && arena.around(Pig.class).size() == 1, "The armour stand did not become a pig");

        arena.closed(() -> {
            var form = arena.form(cow.getUUID());
            helper.assertTrue(form != null && form.realm() == null && form.site().entity() != null
                            && arena.level.getEntity(form.site().entity()) instanceof ArmorStand home && home.isAlive()
                            && TwohSoulEnergy.realmBinding(home).isEmpty(),
                    "At home there is no armour stand: " + form);
            helper.assertTrue(ConversionService.restore(arena.author(), form.id(), () -> true).success(), "The lasting form cannot be undone");
            arena.assertBack(cow);
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_himself")
    public static void heIsHimselfAgainAtHome(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        for (var form : List.of(into(TargetMode.SELF, FormKind.ENTITY, "cow", false), into(TargetMode.SELF, FormKind.BLOCK, "stone", false))) {
            long price = arena.price(HIMSELF, form);
            long forGood = arena.price(HIMSELF, into(TargetMode.SELF, form.result().kind(), form.result().id().getPath(), true));
            helper.assertTrue(forGood > 20 && Math.abs(price - forGood / 10.0) <= 1,
                    "As " + form.result().id() + " he pays " + price + " instead of a tenth of " + forGood);
        }
        arena.write(HIMSELF, into(TargetMode.SELF, FormKind.ENTITY, "cow", false));
        helper.assertTrue(PlayerForms.form(arena.author()).isPresent(), "He is no cow");
        arena.closed(() -> {
            helper.assertTrue(PlayerForms.form(arena.author()).isEmpty(), "He came home as a cow");
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_death")
    public static void whoDiesInHisArenaAsACreatureComesBackAsHimself(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        arena.write(HIMSELF, into(TargetMode.SELF, FormKind.ENTITY, "cow", false));
        var cow = arena.author();
        cow.setHealth(0);
        cow.die(cow.damageSources().genericKill());
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(arena.owner::respawn)
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(arena.author().isAlive() && arena.author().serverLevel() == arena.level
                            && PlayerForms.form(arena.author()).isEmpty(), "He is still a cow in " + arena.author().level().dimension());
                    arena.assertNothingLeft();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_things")
    public static void whatHeMadeABeingOfIsHisAgainAtTheClose(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 3));
        long forGood = arena.fromHisHand("pig", true);
        var lasting = arena.around(Pig.class).getFirst();
        long price = arena.fromHisHand("cow", false);
        long cowForGood = arena.fromHisHand("cow", true);
        helper.assertTrue(forGood > 0 && Math.abs(price - cowForGood / 10.0) <= 1,
                "He paid " + price + " instead of a tenth of " + cowForGood);
        helper.assertTrue(author.getMainHandItem().isEmpty(), "Of three apples there are " + author.getMainHandItem());

        var drop = new ItemEntity(arena.realm, author.getX() + 3, author.getY(), author.getZ(), new ItemStack(Items.COAL, 2), 0, 0, 0);
        drop.setNoGravity(true);
        helper.assertTrue(arena.realm.addFreshEntity(drop), "Could not spawn the coal");
        arena.write(arena.lockOn(drop), into(TargetMode.CROSSHAIR, FormKind.ENTITY, "boat", false));
        helper.assertTrue(drop.getItem().getCount() == 1 && arena.around(Boat.class).size() == 1, "One coal did not become a boat");

        arena.closed(() -> {
            helper.assertTrue(author.getInventory().countItem(Items.APPLE) == 1, "The apple of the cow that ended with the arena is gone");
            helper.assertTrue(arena.level.getEntity(lasting.getUUID()) instanceof Pig, "The pig that lasts did not come home");
            int coal = arena.level.getEntitiesOfClass(ItemEntity.class, new AABB(author.blockPosition()).inflate(4),
                    item -> item.getItem().is(Items.COAL)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertTrue(coal == 2, "Of two pieces of coal " + coal + " came home");
            arena.undoAll();
            helper.assertTrue(arena.level.getEntity(lasting.getUUID()) == null && author.getInventory().countItem(Items.APPLE) == 3,
                    "After the undo at home he has " + author.getInventory().countItem(Items.APPLE) + " apples, and there is "
                            + arena.level.getEntity(lasting.getUUID()));
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_answer")
    public static void hisAnswerOnThePageSaysWhetherItEndsWithTheArena(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var ends = arena.writtenFromThePage(false, 2);
        var lasts = arena.writtenFromThePage(true, 6);
        arena.closed(() -> {
            for (int i = 0; i < 3; i++) {
                helper.assertTrue(arena.statesAtHome(ends.get(i)) == 0 && arena.statesAtHome(lasts.get(i)) == 1,
                        "On cow " + i + " that he wrote on until the arena closes is left " + arena.statesAtHome(ends.get(i))
                                + ", on the one he wrote on to last " + arena.statesAtHome(lasts.get(i)));
            }
            arena.assertBack(ends.getLast());
            var form = arena.form(lasts.getLast().getUUID());
            helper.assertTrue(arena.form(ends.getLast().getUUID()) == null && form != null && form.realm() == null
                    && arena.level.getEntity(form.site().entity()) instanceof ArmorStand, "The lasting armour stand is " + form);

            // Outside his own arena the answer means nothing.
            var cow = arena.cow(new BlockPos(3, 2, 3));
            helper.assertTrue(OverwriteMarks.contact(arena.author(), cow), "Could not mark the cow at home");
            var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, cow.getUUID(), false);
            var order = TwohAuthorScene.order("will_pacify");
            helper.assertValueEqual(arena.price(bound, order), arena.price(bound, order.withPermanent(true)), "The price at home");
            arena.write(bound, order);
            helper.assertTrue(OverwriteStates.records(cow).getFirst().realm() == null, "What he wrote at home ends with an arena");
        }).thenSucceed();
    }

    /** A rewind leaves alone who was written on since its moment, but nobody for what was written on him in an arena before that. */
    @GameTest(template = "empty", batch = BATCH + "_rewound")
    public static void noRewindAtHomeTakesBackWhatHeWroteOnAGuestToLast(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var written = arena.guest(TwohAuthorScene.TARGET);
        var unwritten = arena.guest(TwohAuthorScene.OTHER);
        long first = arena.level.getGameTime() - 1;
        arena.write(written, TwohAuthorScene.order("will_pacify").withPermanent(true));
        arena.closed(() -> {
            helper.assertTrue(arena.statesAtHome(written) == 1 && TimeImmunities.exemptFromRewind(arena.level, written.getUUID(), first),
                    "A rewind at home takes back what he wrote on " + written);
            helper.assertFalse(TimeImmunities.exemptFromRewind(arena.level, unwritten.getUUID(), first), "A rewind leaves " + unwritten + " alone");
        }).thenExecuteAfter(2, () -> {
            long second = arena.level.getGameTime() - 1;
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(arena.author()), 45), "Could not open the second arena");
            arena.enter((LivingEntity) arena.loaded(written.getUUID()));
            helper.assertTrue(RealmService.back(arena.author()), "The second arena did not close");
            helper.assertTrue(arena.statesAtHome(written) == 1, "What he wrote to last is gone");
            helper.assertFalse(TimeImmunities.exemptFromRewind(arena.level, written.getUUID(), second),
                    "He is left alone for what was written on him before the moment");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_over")
    public static void whatLastsTakesThePlaceOfWhatWouldHaveEnded(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var calm = arena.being(EntityType.COW, 2);
        var quick = arena.being(EntityType.COW, 3);
        for (boolean lasting : List.of(false, true)) {
            arena.write(calm, TwohAuthorScene.order("will_pacify").withPermanent(lasting));
            arena.write(quick, TwohAuthorScene.order("individual_time", 2).withPermanent(lasting));
        }
        var creature = arena.being(EntityType.COW, 4);
        arena.write(creature, into(TargetMode.CROSSHAIR, FormKind.ENTITY, "pig", false));
        arena.write(arena.around(Pig.class).getFirst(), into(TargetMode.CROSSHAIR, FormKind.ENTITY, "sheep", true));
        var thing = arena.being(EntityType.COW, -3);
        arena.write(thing, into(TargetMode.CROSSHAIR, FormKind.ENTITY, "armor_stand", false));
        arena.write(arena.lockOn(arena.around(ArmorStand.class).getFirst()), into(TargetMode.CROSSHAIR, FormKind.ENTITY, "pig", true));

        arena.closed(() -> {
            helper.assertTrue(arena.statesAtHome(calm) == 1 && arena.statesAtHome(quick) == 1
                            && IndividualTimeOverwrite.currentRate(arena.level.getEntity(quick.getUUID())) == 2,
                    "What he wrote once more to last has ended with the arena");
            for (var being : List.of(creature, thing)) {
                var form = arena.form(being.getUUID());
                helper.assertTrue(form != null && form.realm() == null && arena.level.getEntity(form.site().entity()) instanceof LivingEntity body
                                && body.isAlive() && (being == creature ? body instanceof Sheep : body instanceof Pig),
                        "What he made of a cow to last is " + form);
                helper.assertTrue(ConversionService.restore(arena.author(), form.id(), () -> true).success(), "It cannot be undone");
                arena.assertBack(being);
            }
            arena.assertNothingLeft();
        }).thenSucceed();
    }

    /** As a block he walks about. */
    static TwohOverwriteOrder into(TargetMode mode, FormKind kind, String id, boolean forGood) {
        var answers = new FormAnswers(0, mode == TargetMode.SELF && kind == FormKind.BLOCK, false, false);
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), mode, 0, "", "", forGood, null,
                new TwohOverwriteOrder.ResultSelection(kind, ResourceLocation.withDefaultNamespace(id), 1, answers));
    }

    /** His own arena, with his Stand beside him. */
    static final class Arena extends TwohAuthorScene {
        final ServerLevel realm;

        Arena(GameTestHelper helper) throws IOException {
            super(helper);
            TwohRealmGameTests.heavenLevel(level);
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(author()), 45), "Could not open the arena");
            realm = author().serverLevel();
            helper.assertTrue(realm != level && StandPower.get(author()).getSummonedStandEntity() != null, "He is not in it with his Stand");
            TwohOwnedItems.add(author(), Items.GOLD_BLOCK);
            TwohOwnedItems.add(author(), Items.STONE);
        }

        <T extends Mob> T being(EntityType<T> kind, int offset) {
            var being = kind.create(realm);
            being.removeFreeWill();
            being.setNoGravity(true);
            being.setPos(author().position().add(offset, 0, 0));
            TwohTestIsolation.of(helper).guard(being);
            helper.assertTrue(realm.addFreshEntity(being), "Could not spawn " + kind);
            return being;
        }

        /** A cow from home that is taken in. */
        LivingEntity guest(BlockPos at) {
            return enter(cow(at));
        }

        LivingEntity enter(LivingEntity being) {
            var beside = being.position().subtract(helper.absoluteVec(Vec3.ZERO));
            var guest = RealmService.admitSummonedTrace(author(), being, author().position().add(beside));
            helper.assertTrue(guest instanceof LivingEntity && guest.level() == realm, "The arena did not take in " + being);
            return (LivingEntity) guest;
        }

        StandEntity stand() {
            return StandPower.get(author()).getSummonedStandEntity();
        }

        TwohOverwriteRuntime.Bound lockOn(Entity thing) {
            return TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, OverwriteTargetLock.on(thing, stand()));
        }

        /**
         * With this answer he calms one cow, then two at once, and makes an armour stand of a fourth, all from the page.
         *
         * @return the four cows
         */
        List<Cow> writtenFromThePage(boolean lasting, int offset) {
            var cows = List.of(being(EntityType.COW, offset), being(EntityType.COW, offset + 1), being(EntityType.COW, offset + 2),
                    being(EntityType.COW, offset + 3));
            var calm = order("will_pacify").withPermanent(lasting);
            fromThePage(calm, cows.get(0));
            fromThePage(calm, cows.get(1), cows.get(2));
            fromThePage(into(TargetMode.CROSSHAIR, FormKind.ENTITY, "armor_stand", lasting), cows.get(3));
            return cows;
        }

        /** The page asks for the price and presses. What he sees is what he pays, a tenth of the whole price if it ends with the arena. */
        private void fromThePage(TwohOverwriteOrder order, LivingEntity... targets) {
            long tenth = 0;
            long whole = 0;
            for (var target : targets) {
                helper.assertTrue(OverwriteMarks.contact(author(), target), "Could not mark " + target);
                var bound = new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false);
                long full = price(bound, order.withPermanent(true));
                whole += full;
                tenth += (full + 9) / 10;
            }
            var page = page();
            var rows = Arrays.stream(targets).map(target -> page.marks().stream().filter(mark -> mark.entityId() == target.getId())
                    .findFirst().orElseThrow().row()).toList();
            var asked = rows.stream().map(row -> new OverwriteQuotes.Selection(new TargetRef(TargetKind.MARK, row), order.wire(-1))).toList();
            TwohOverwriteChecks.quoteOperations(author(), new OverwriteQuotes.Request(page.nonce(), 0, asked));
            long shown = owner.drain(OverwriteQuotes.Reply.class).getLast().quotes().stream().mapToLong(OverwriteQuotes.Quote::souls).sum();
            helper.assertTrue(whole > tenth && shown == (order.permanent() ? whole : tenth),
                    order.id() + " shows " + shown + " souls instead of " + (order.permanent() ? whole : tenth));
            long souls = TwohSoulEnergy.get(author());
            TwohOverwriteWrites.arm(author(), rows.size() > 1 ? new Arm(page.nonce(), rows, order.wire(-1), -1)
                    : new Arm(page.nonce(), asked.getFirst().target(), order.wire(-1), -1).withShownTotal(shown));
            helper.assertValueEqual(souls - TwohSoulEnergy.get(author()), shown, "What he paid for " + order.id());
        }

        int statesAtHome(LivingEntity being) {
            assertBack(being);
            return OverwriteStates.records(level.getEntity(being.getUUID())).size();
        }

        long price(LivingEntity target, FormKind kind, String id, boolean forGood) {
            helper.assertTrue(OverwriteMarks.contact(author(), target), "Could not mark " + target);
            return price(new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false),
                    into(TargetMode.CROSSHAIR, kind, id, forGood));
        }

        long price(TwohOverwriteRuntime.Bound target, TwohOverwriteOrder order) {
            var check = TwohOverwriteChecks.check(author(), target, order);
            helper.assertValueEqual(check.code(), Code.OK, "The answer to " + order.result());
            return check.cost();
        }

        /** @return what it cost */
        long fromHisHand(String creature, boolean forGood) {
            long souls = TwohSoulEnergy.get(author());
            write(new TwohOverwriteRuntime.Bound(TargetKind.HELD_MAIN, null, false), into(TargetMode.HELD_MAIN, FormKind.ENTITY, creature, forGood));
            return souls - TwohSoulEnergy.get(author());
        }

        <T extends Entity> List<T> around(Class<T> kind) {
            return realm.getEntitiesOfClass(kind, new AABB(author().blockPosition()).inflate(12), Entity::isAlive);
        }

        /** Everybody in it goes home, once the arena is all there. */
        GameTestSequence closed(Runnable athome) {
            return closed(() -> {}, athome);
        }

        /** As above. What is {@code written} last can have a time that runs out only after that. */
        GameTestSequence closed(Runnable written, Runnable athome) {
            return helper.startSequence()
                    .thenWaitUntil(() -> helper.assertTrue(realm.areEntitiesLoaded(author().chunkPosition().toLong()), "The arena is still loading"))
                    .thenExecute(() -> {
                        written.run();
                        helper.assertTrue(RealmService.back(author()) && author().serverLevel() == level, "The arena did not close");
                        athome.run();
                    });
        }

        /** Presses the undo of every row on his list. */
        void undoAll() {
            for (var row : TwohOverwriteView.authored(author())) {
                NetworkRegistry.handleModdedPayload(author().connection, new ServerboundCustomPayloadPacket(new EndProcess(row.id())));
            }
        }

        void assertNothingLeft() {
            var left = TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author()));
            helper.assertFalse(left.contains("form"), "On his list is left " + left);
            helper.assertTrue(ConversionService.recordsFor(author()).isEmpty(), "Left on record: " + ConversionService.recordsFor(author()));
        }

        @Override void close() {
            if (author() != null) RealmService.back(author());
            super.close();
        }
    }
}
