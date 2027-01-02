package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * What a Love Train runs with is counted part by part, by the registry's token, before it begins, while it runs and after it
 * has ended in each way there is: every part lies in one place, none is lost and none is there twice.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CLoveTrainGoodsGameTests {
    private static final int TIMEOUT = 40 + GameTestChunkTickets.WAIT_TICKS;
    private static final String BATCH = "d4c_lt_goods";
    private static final Vec3 USER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final ResourceLocation TICKET = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final Component NAME = Component.literal("Named part");
    /** So many of the user's parts are absorbed, the others are in the bag. */
    private static final int IN_BODY = 5;

    private D4CLoveTrainGoodsGameTests() {}

    /** Whose parts it runs with, and whether there is a vessel. */
    private enum Goods { USERS_ALONE, USERS_WITH_A_VESSEL, THE_VESSELS }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void theUsersExitGivesEveryPartBackWhereItWas(GameTestHelper helper) {
        each(helper, scene -> {
            scene.start();
            scene.exit();
            scene.asBefore("after the user's exit");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void theEndOfItsTimeGivesEveryPartBackWhereItWas(GameTestHelper helper) {
        each(helper, scene -> {
            scene.start();
            scene.user.removeEffect(D4CAddon.LOVE_TRAIN);
            D4CCorpseService.tickPlayer(scene.user);
            scene.asBefore("after its time");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aLogoutLosesNothing(GameTestHelper helper) {
        each(helper, scene -> {
            scene.start();
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(scene.user));
            CompoundTag saved = scene.user.saveWithoutId(new CompoundTag());
            scene.user.discard();
            ServerPlayer back = D4CCorpseTestPlayers.silent(helper, scene.user.getGameProfile(), USER);
            back.load(saved);
            scene.user = back;
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(back));
            boolean runsOn = D4CPhase2BService.ownsLoveTrainCorpse(back);
            helper.assertTrue(runsOn == (scene.goods == Goods.USERS_ALONE), scene.goods + ": the train runs on: " + runsOn);
            if (runsOn) {
                scene.taken();
                scene.exit();
            }
            scene.asBefore("after a logout");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aDeathThatAPartPaysForCostsThatPartAlone(GameTestHelper helper) {
        each(helper, scene -> {
            scene.start();
            LivingEntity holder = scene.holder();
            holder.setHealth(0.0F);
            holder.die(holder.damageSources().generic());
            helper.assertTrue(holder.isAlive() && !D4CPhase2BService.ownsLoveTrainCorpse(scene.user),
                    scene.goods + ": the holder is dead, or the train still has the parts");
            var after = scene.places("after a death a part paid for");
            helper.assertTrue(after.values().stream().filter("ground"::equals).count() == 1,
                    scene.goods + ": not one part fell: " + after);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void whatAVesselHadFallsOnceWhenItDies(GameTestHelper helper) {
        run(helper, Goods.THE_VESSELS, scene -> {
            scene.start();
            D4CDeathRescueGameTests.savedAgo(scene.vessel, 0);
            scene.vessel.setHealth(0.0F);
            scene.vessel.die(scene.vessel.damageSources().generic());
            helper.assertTrue(scene.vessel.isDeadOrDying() && !D4CPhase2BService.ownsLoveTrainCorpse(scene.user),
                    "the vessel lives, or the train still has the heart");
            var after = scene.places("after its death");
            helper.assertTrue(after.values().stream().allMatch("ground"::equals), "not all fell: " + after);
        });
        helper.succeed();
    }

    // As ever: what is on the train is protected, so a user who really dies has it again when they come back.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aUserWhoDiesHasEveryPartAfterTheRespawn(GameTestHelper helper) {
        var rule = helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean before = rule.get();
        var server = helper.getLevel().getServer();
        try {
            for (Goods goods : List.of(Goods.USERS_ALONE, Goods.USERS_WITH_A_VESSEL)) {
                for (boolean keep : new boolean[] {false, true}) {
                    rule.set(keep, server);
                    run(helper, goods, scene -> {
                        scene.start();
                        ServerPlayer dead = scene.user;
                        D4CDeathRescueGameTests.savedAgo(dead, 0);
                        dead.setHealth(0.0F);
                        dead.die(dead.damageSources().generic());
                        helper.assertTrue(dead.isDeadOrDying() && !D4CPhase2BService.ownsLoveTrainCorpse(dead),
                                goods + ": the user lives, or the train still has the parts");
                        helper.assertTrue(scene.places("on the death screen").values().stream().noneMatch("ground"::equals),
                                goods + ": a part fell");
                        dead.discard();
                        scene.user = D4CCorpseTestPlayers.silent(helper, dead.getGameProfile(), USER);
                        scene.user.restoreFrom(dead, false);
                        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(scene.user, false));
                        D4CCorpseEvents.scan(scene.user);
                        // they waited on the death screen, so they take the free slots as they come
                        scene.before.replaceAll((part, place) -> place.startsWith("bag") ? "bag" : place);
                        var after = scene.places("after the respawn");
                        after.replaceAll((part, place) -> place.startsWith("bag") ? "bag" : place);
                        helper.assertTrue(after.equals(scene.before), goods + " after the respawn, keepInventory " + keep
                                + ": were in " + scene.before + ", are in " + after);
                    });
                }
            }
        }
        finally {
            rule.set(before, server);
        }
        helper.succeed();
    }

    // An operator let the heart go, so the next one may be found: the train must not bring the old one back.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aPartLawfullyGoneInTheMeantimeIsNotGivenAgain(GameTestHelper helper) {
        each(helper, scene -> {
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            scene.start();
            helper.assertTrue(scene.registry.release(heart, scene.tokens.remove(heart)), scene.goods + ": the heart was not let go");
            scene.exit();
            helper.assertTrue(scene.registry.instances(heart).isEmpty() && scene.registry.mayIssue(heart, false, scene.user.server)
                            && !D4CSaintCorpse.hasPart(scene.user, D4CSaintCorpse.id(heart))
                            && !D4CSaintCorpse.hasPart(scene.vessel, D4CSaintCorpse.id(heart)),
                    scene.goods + ": the train gave the heart back a second time");
            scene.before.remove(heart);
            scene.asBefore("after the heart was let go");
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void withAFullBagThePartsWaitForRoom(GameTestHelper helper) {
        for (Goods goods : List.of(Goods.USERS_ALONE, Goods.USERS_WITH_A_VESSEL)) {
            for (boolean runsOut : new boolean[] {false, true}) run(helper, goods, scene -> {
                scene.start();
                var bag = scene.user.getInventory().items;
                bag.replaceAll(empty -> new ItemStack(Items.COBBLESTONE, 64));
                if (runsOut) {
                    scene.user.removeEffect(D4CAddon.LOVE_TRAIN);
                    D4CCorpseService.tickPlayer(scene.user);
                } else {
                    scene.exit();
                }
                String said = D4CCorpseTestPlayers.told(scene.user).getLast();
                helper.assertTrue("message.rotp_d4c.corpse_no_room".equals(said), goods + ", runs out " + runsOut + ": is told " + said);
                helper.assertTrue(bag.stream().allMatch(stack -> stack.is(Items.COBBLESTONE)), goods + ": the bag lost something");
                var after = scene.places("with a full bag");
                scene.before.forEach((part, place) -> helper.assertTrue((place.equals("body") ? "body" : "waiting").equals(after.get(part)),
                        goods + ": " + part + " was in the " + place + " and is now: " + after.get(part)));
                bag.replaceAll(full -> ItemStack.EMPTY);
                D4CCorpseEvents.scan(scene.user);
                scene.places("with room again").forEach((part, place) -> helper.assertTrue(
                        "body".equals(scene.before.get(part)) ? "body".equals(place) : place.startsWith("bag"),
                        goods + ": with room again " + part + " is in the " + place));
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aFullBagDoesNotCostTheUserTheLifeAPartPaysFor(GameTestHelper helper) {
        for (Goods goods : List.of(Goods.USERS_ALONE, Goods.USERS_WITH_A_VESSEL)) {
            run(helper, goods, scene -> {
                // Nothing in the body: whatever pays has to come from what waits.
                for (ResourceLocation id : List.copyOf(D4CSaintCorpse.absorbed(scene.user))) {
                    ItemStack out = D4CCorpseEvents.takeOut(helper.getLevel(), scene.user.getUUID(), D4CSaintCorpse.part(id),
                            scene.user, scene.user.blockPosition());
                    helper.assertFalse(out.isEmpty(), "Fixture: " + id + " did not come out");
                    D4CCorpseEvents.give(scene.user, out);
                }
                D4CCorpseEvents.scan(scene.user);
                scene.start();
                scene.user.getInventory().items.replaceAll(empty -> new ItemStack(Items.COBBLESTONE, 64));
                scene.user.setHealth(0.0F);
                scene.user.die(scene.user.damageSources().generic());
                var after = scene.places("after a death a part paid for, with a full bag");
                helper.assertTrue(scene.user.isAlive() && after.values().stream().filter("ground"::equals).count() == 1
                                && after.values().stream().filter("waiting"::equals).count() == after.size() - 1,
                        goods + ": alive " + scene.user.isAlive() + ", the parts: " + after);
            });
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aSlotFilledMeanwhileIsLeftAlone(GameTestHelper helper) {
        for (Goods goods : List.of(Goods.USERS_ALONE, Goods.USERS_WITH_A_VESSEL)) {
            run(helper, goods, scene -> {
                scene.start();
                int slot = 9 + IN_BODY;
                var bag = scene.user.getInventory();
                for (int filled = 0; filled <= slot; filled++) bag.setItem(filled, new ItemStack(Items.DIAMOND));
                scene.exit();
                helper.assertTrue(bag.getItem(slot).is(Items.DIAMOND), goods + ": the diamond is gone");
                // the first free one behind those of the others, and every other part in its own
                scene.before.put(scene.named, "bag " + (9 + D4CSaintCorpse.parts().size()));
                scene.asBefore("after one slot was filled");
            });
        }
        helper.succeed();
    }

    // Whoever leaves the End by its portal for the first time gets a new body, and is not dead.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void leavingTheEndKeepsTheTrainAndItsGoods(GameTestHelper helper) {
        each(helper, scene -> {
            scene.start();
            ServerPlayer old = scene.user;
            CompoundTag before = old.getPersistentData();
            before.putLong("rotp_d4c.phase2b.spine_ready_at", 123_456_789L);
            CompoundTag finder = new CompoundTag();
            finder.putString("CurrentTarget", "heart");
            before.put(D4CCorpseFinderService.FINDER_TAG, finder);
            old.serverLevel().removePlayerImmediately(old, Entity.RemovalReason.CHANGED_DIMENSION);
            scene.user = D4CCorpseTestPlayers.silent(helper, old.getGameProfile(), USER);
            scene.user.restoreFrom(old, true);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(scene.user, true));
            D4CCorpseEvents.scan(scene.user);

            CompoundTag now = scene.user.getPersistentData();
            helper.assertTrue(finder.equals(now.get(D4CCorpseFinderService.FINDER_TAG))
                            && now.getLong("rotp_d4c.phase2b.spine_ready_at") == 123_456_789L,
                    scene.goods + ": the finder's target or the spine's clock is gone: " + now);
            helper.assertTrue(scene.user.hasEffect(D4CAddon.LOVE_TRAIN) && D4CPhase2BService.ownsLoveTrainCorpse(scene.user)
                    && D4CLoveTrainVessel.isCarrying(scene.vessel) == (scene.goods != Goods.USERS_ALONE),
                    scene.goods + ": the train did not come along");
            scene.taken();
            scene.user.removeEffect(D4CAddon.LOVE_TRAIN);
            D4CCorpseService.tickPlayer(scene.user);
            scene.asBefore("after the way out of the End");
        });
    }

    // The registry still has the rows of a body that took its parts in while uniqueness was on.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void withUniquenessOffSinceTheBodyKeepsItsParts(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer user = D4CCorpseTestPlayers.silent(helper, "lt-goods-off", USER);
            stand(helper, user, D4CAddon.D4C.getId());
            D4CCorpseTestPlayers.issueWhole(helper, registry, user, 9);
            for (int slot = 9; slot < 9 + D4CSaintCorpse.parts().size(); slot++) {
                helper.assertTrue(D4CCorpseEvents.absorb(user, user.getInventory().getItem(slot)).isEmpty(), "Fixture: not taken in");
            }
            D4CCorpseRegistry.setTestEnforcement(false);
            helper.assertTrue(!D4CCorpseRegistry.enforced(user.server) && D4CSaintCorpse.absorbedAll(user)
                            && D4CPhase2BService.execute(Mode.LOVE_TRAIN, user.serverLevel(), user)
                            && D4CSaintCorpse.absorbed(user).isEmpty(), "Fixture: Love Train did not begin");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, user.serverLevel(), user)
                            && D4CSaintCorpse.absorbedAll(user) && D4CCorpseTestPlayers.carriedParts(user) == 0,
                    "The body did not get its parts back: " + D4CSaintCorpse.absorbed(user) + ", carried "
                            + D4CCorpseTestPlayers.carriedParts(user));
        });
        helper.succeed();
    }

    // The heart of the vessel's hand is on the train. Its body, with the others, goes with its chunk.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aVesselThatIsNotLoadedLeavesItsLentPartToTheUser(GameTestHelper helper) {
        run(helper, Goods.THE_VESSELS, scene -> {
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            scene.start();
            scene.vessel.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            int interval = D4CLoveTrainManga.USER_CHECK_TICKS;
            scene.user.tickCount += interval - scene.user.tickCount % interval;
            D4CLoveTrainManga.tickUser(scene.user);
            helper.assertTrue(!D4CPhase2BService.ownsLoveTrainCorpse(scene.user) && !scene.user.hasEffect(D4CAddon.LOVE_TRAIN),
                    "Love Train ran on without its vessel");
            scene.before.put(heart, "bag 0");
            scene.asBefore("after the vessel's chunk was unloaded");
        });
        helper.succeed();
    }

    // With uniqueness on, the place in the body stays the lent part's: a second one is not taken in meanwhile.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aPartTakenInMeanwhileCostsNeitherOfTheTwo(GameTestHelper helper) {
        Item ears = D4CSaintCorpse.parts().getFirst();
        run(helper, Goods.USERS_ALONE, scene -> {
            helper.assertTrue("body".equals(scene.before.get(ears)) && scene.registry.setLimit(ears, 2), "Fixture: the ears");
            scene.start();
            ItemStack second = new ItemStack(ears);
            helper.assertTrue(scene.registry.allocateForIssue(second, false, scene.user)
                    && D4CCorpseEvents.absorb(scene.user, second) == second && second.getCount() == 1,
                    "A second part took the place of the one on the train");
            scene.exit();
            helper.assertTrue(scene.registry.activeStack(second) && scene.tokens.get(ears).equals(
                    scene.registry.body(ears, scene.user.getUUID()).token()), "One of the two is gone");
        });
        ServerPlayer user = D4CCorpseTestPlayers.silent(helper, "lt-goods-second", USER);
        try {
            stand(helper, user, D4CAddon.D4C.getId());
            for (Item part : D4CSaintCorpse.parts()) D4CCorpseEvents.absorb(user, new ItemStack(part));
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, user.serverLevel(), user)
                            && D4CCorpseEvents.absorb(user, new ItemStack(ears)).isEmpty(),
                    "Fixture: without uniqueness the second was not taken in");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, user.serverLevel(), user)
                            && D4CSaintCorpse.absorbedAll(user) && D4CCorpseTestPlayers.carriedParts(user) == 1
                            && user.getInventory().countItem(ears) == 1,
                    "Without uniqueness one of the two is gone: " + user.getInventory().items);
        }
        finally {
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void withoutUniquenessTheGoodsAddUpToo(GameTestHelper helper) {
        ServerPlayer user = D4CCorpseTestPlayers.silent(helper, "lt-goods-plain", USER);
        try {
            helper.assertFalse(D4CCorpseRegistry.enforced(user.server), "Fixture: uniqueness is on");
            stand(helper, user, D4CAddon.D4C.getId());
            D4CCorpseTestPlayers.giveWhole(user, 0);
            for (int slot = 0; slot < IN_BODY; slot++) {
                D4CCorpseEvents.absorb(user, user.getInventory().getItem(slot));
            }
            user.getInventory().getItem(IN_BODY).set(DataComponents.CUSTOM_NAME, NAME);
            Item named = user.getInventory().getItem(IN_BODY).getItem();
            var body = D4CSaintCorpse.absorbed(user);
            int carried = D4CSaintCorpse.parts().size() - IN_BODY;
            helper.assertTrue(body.size() == IN_BODY && D4CCorpseTestPlayers.carriedParts(user) == carried, "Fixture: the parts");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN, user.serverLevel(), user)
                            && D4CSaintCorpse.absorbed(user).isEmpty() && D4CCorpseTestPlayers.carriedParts(user) == 0,
                    "Love Train did not take every part");
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, user.serverLevel(), user)
                            && Set.copyOf(D4CSaintCorpse.absorbed(user)).equals(Set.copyOf(body))
                            && D4CCorpseTestPlayers.carriedParts(user) == carried && D4CSaintCorpse.hasWhole(user)
                            && user.getInventory().items.stream().anyMatch(stack -> stack.is(named)
                                    && NAME.equals(stack.get(DataComponents.CUSTOM_NAME))),
                    "Love Train did not give every part back: " + D4CSaintCorpse.absorbed(user) + ", " + user.getInventory().items);
        }
        finally {
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    // Until R778 a body's parts were lent without rows, and there was a pair of legs.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void aTrainSavedBeforeTheElevenPartsGivesItsBodyBack(GameTestHelper helper) {
        run(helper, Goods.USERS_ALONE, scene -> {
            var data = scene.user.getPersistentData();
            scene.start();
            D4CCorpseLoan.KEYS.forEach(data::remove);
            data.putBoolean("rotp_d4c.phase2b.love_train_absorbed_form", true);
            scene.exit();
            scene.tokens.forEach((part, token) -> {
                var entry = scene.registry.body(part, scene.user.getUUID());
                helper.assertTrue(entry != null && entry.state() == State.ABSORBED && token.equals(entry.token())
                                && D4CSaintCorpse.hasAbsorbed(scene.user, part) && scene.registry.instances(part).size() == 1,
                        part + " did not come back into the body");
            });
            helper.assertTrue(D4CCorpseTestPlayers.carriedParts(scene.user) == 0 && !D4CPhase2BService.ownsLoveTrainCorpse(scene.user),
                    "A part is there twice, or the loan is still open");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = BATCH)
    public static void withOnePartMissingNothingIsTaken(GameTestHelper helper) {
        each(helper, scene -> {
            Item last = D4CSaintCorpse.parts().getLast();
            // out of the world without a word to the registry, as into a box
            if (scene.goods == Goods.THE_VESSELS) {
                scene.registry.release(last, scene.tokens.get(last));
                D4CNpcCustody.removeBody(scene.vessel, last);
            }
            else {
                scene.user.getInventory().items.replaceAll(stack -> stack.is(last) ? ItemStack.EMPTY : stack);
            }
            scene.tokens.remove(last);
            scene.before.remove(last);
            helper.assertTrue(!D4CCorpseLoan.canLend(scene.holder())
                            && !D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, scene.user)
                            && !D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), scene.user)
                            && !scene.user.hasEffect(D4CAddon.LOVE_TRAIN) && !D4CPhase2BService.ownsLoveTrainCorpse(scene.user),
                    scene.goods + ": Love Train began without " + last);
            scene.asBefore("after a refused start");
        });
    }

    private static void each(GameTestHelper helper, Consumer<Scene> test) {
        for (Goods goods : Goods.values()) run(helper, goods, test);
        helper.succeed();
    }

    private static void stand(GameTestHelper helper, LivingEntity living, ResourceLocation id) {
        PowerClass.STAND.attachPower(living);
        helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.get(living), StandInstance.fromExistingStandId(id)).applied(),
                "Fixture: no Stand for " + living);
    }

    private static void run(GameTestHelper helper, Goods goods, Consumer<Scene> test) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            boolean loaded = D4CLoveTrainManga.testTicketToRideLoaded;
            var ticket = D4CLoveTrainManga.testVesselStand;
            D4CLoveTrainManga.testTicketToRideLoaded = goods != Goods.USERS_ALONE;
            D4CLoveTrainManga.testVesselStand = TICKET;
            Scene scene = new Scene(helper, registry, goods);
            try {
                scene.fill();
                test.accept(scene);
            }
            finally {
                D4CLoveTrainManga.testTicketToRideLoaded = loaded;
                D4CLoveTrainManga.testVesselStand = ticket;
                if (!scene.vessel.isRemoved()) scene.vessel.discard();
                scene.ground().forEach(Entity::discard);
            }
        });
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final D4CCorpseRegistry registry;
        private final Goods goods;
        private final Husk vessel;
        private final Map<Item, UUID> tokens = new LinkedHashMap<>();
        private Map<Item, String> before;
        private ServerPlayer user;
        @Nullable private Item named;

        Scene(GameTestHelper helper, D4CCorpseRegistry registry, Goods goods) {
            this.helper = helper;
            this.registry = registry;
            this.goods = goods;
            user = D4CCorpseTestPlayers.silent(helper, "lt-goods-user", USER);
            vessel = helper.spawnWithNoFreeWill(EntityType.HUSK, USER.add(2.0D, 0.0D, 0.0D));
            vessel.setNoGravity(true);
        }

        void fill() {
            stand(helper, user, D4CAddon.D4C.getId());
            stand(helper, vessel, TICKET);
            if (goods == Goods.THE_VESSELS) {
                named = D4CAddon.SAINT_CORPSE_HEART.get();
                D4CCorpseTestPlayers.giveWhole(helper, vessel, named);
                vessel.getMainHandItem().set(DataComponents.CUSTOM_NAME, NAME);
                for (Item part : D4CSaintCorpse.parts()) tokens.put(part, registry.entry(part).token());
            }
            else {
                tokens.putAll(D4CCorpseTestPlayers.issueWhole(helper, registry, user, 9));
                for (int slot = 9; slot < 9 + IN_BODY; slot++) {
                    helper.assertTrue(D4CCorpseEvents.absorb(user, user.getInventory().getItem(slot)).isEmpty(), "Fixture: not taken in");
                }
                user.getInventory().getItem(9 + IN_BODY).set(DataComponents.CUSTOM_NAME, NAME);
                named = user.getInventory().getItem(9 + IN_BODY).getItem();
            }
            before = places("before");
        }

        LivingEntity holder() {
            return goods == Goods.THE_VESSELS ? vessel : user;
        }

        void start() {
            helper.assertTrue(D4CPhase2BService.canExecute(Mode.LOVE_TRAIN, user)
                            && D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), user)
                            && D4CPhase2BService.ownsLoveTrainCorpse(user)
                            && D4CLoveTrainVessel.isCarrying(vessel) == (goods != Goods.USERS_ALONE),
                    goods + ": Love Train did not begin");
            taken();
        }

        /** What was the user's, and what the vessel held, is on the train. What the vessel had absorbed stays in it. */
        void taken() {
            tokens.forEach((part, token) -> {
                boolean stays = goods == Goods.THE_VESSELS && "vessel's body".equals(before.get(part));
                var found = find(part);
                helper.assertTrue(stays ? found.equals(List.of("vessel's body")) : found.isEmpty(),
                        goods + ": while it runs " + part + " is in " + found);
                var entry = registry.instance(part, token);
                helper.assertTrue(entry != null && registry.instances(part).size() == 1
                                && entry.state() == (stays ? State.ABSORBED : State.LOVE_TRAIN),
                        goods + ": the registry does not know that " + part + " is on the train");
            });
        }

        void exit() {
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), user)
                    && !D4CPhase2BService.ownsLoveTrainCorpse(user), goods + ": the user could not end Love Train");
        }

        void asBefore(String when) {
            var after = places(when);
            helper.assertTrue(after.equals(before), goods + " " + when + ": were in " + before + ", are in " + after);
            if (named != null && tokens.containsKey(named)) {
                var stack = goods != Goods.THE_VESSELS ? user.getInventory().items.stream().filter(there -> there.is(named)).findFirst()
                        : vessel.getMainHandItem().is(named) ? java.util.Optional.of(vessel.getMainHandItem())
                        : user.getInventory().items.stream().filter(there -> there.is(named)).findFirst();
                helper.assertTrue(stack.isPresent() && NAME.equals(stack.get().get(DataComponents.CUSTOM_NAME)),
                        goods + " " + when + ": the named part lost its name: " + stack);
            }
            // a late second end finds nothing to give
            D4CPhase2BService.returnLoveTrainCorpse(user);
            helper.assertTrue(places(when + ", asked again").equals(after), goods + " " + when + ": a second end changed something");
        }

        /** The one place of each part. */
        Map<Item, String> places(String when) {
            Map<Item, String> places = new LinkedHashMap<>();
            tokens.forEach((part, token) -> {
                var found = find(part);
                var entries = registry.instances(part);
                helper.assertTrue(found.size() == 1 && entries.size() == 1 && token.equals(entries.getFirst().token()),
                        goods + " " + when + ": " + part + " is in " + found + ", in the registry " + entries.stream()
                                .map(entry -> entry.state() + " " + entry.holderKind()).toList());
                places.put(part, found.getFirst());
            });
            return places;
        }

        private List<String> find(Item part) {
            List<String> found = new ArrayList<>();
            if (D4CSaintCorpse.hasAbsorbed(user, part) && registry.body(part, user.getUUID()) != null) found.add("body");
            for (int slot = 0; slot < user.getInventory().getContainerSize(); slot++) {
                add(found, "bag " + slot, part, user.getInventory().getItem(slot));
            }
            for (ItemStack stack : D4CCorpseEvents.corpseReturns(user)) add(found, "waiting", part, stack);
            for (ItemEntity drop : ground()) add(found, "ground", part, drop.getItem());
            if (D4CSaintCorpse.hasAbsorbed(vessel, part) && registry.body(part, vessel.getUUID()) != null) found.add("vessel's body");
            D4CNpcCustody.visitSlots(vessel, (slot, stack) -> add(found, "vessel's " + slot, part, stack));
            return found;
        }

        private void add(List<String> found, String place, Item part, ItemStack stack) {
            if (!stack.is(part)) return;
            found.add(registry.activeStack(stack) && tokens.get(part).equals(stack.get(D4CSaintCorpse.TOKEN.get())) ? place
                    : place + " (no original)");
        }

        List<ItemEntity> ground() {
            return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(6.0D),
                    drop -> drop.isAlive() && D4CSaintCorpse.isCorpse(drop.getItem()));
        }
    }
}
