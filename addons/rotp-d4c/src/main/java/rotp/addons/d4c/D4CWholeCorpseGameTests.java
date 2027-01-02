package rotp.addons.d4c;

import static rotp.addons.d4c.D4CCorpseUniquenessGameTests.enforced;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The whole corpse saves a body with or without a Stand at the cost of one part. The next blow, within the cooldown, kills.
 * The World Over Heaven is exempt. A Stand user with every part also keeps their Stand against theft and nullification.
 * The spine's own rescue comes first and costs no part, so the tests spend it before. Fewer parts and the cooldown:
 * {@link D4CDeathRescueGameTests}.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CWholeCorpseGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final Vec3 HOLDER = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CWholeCorpseGameTests() {}

    @GameTest(template = "empty", batch = "d4c_whole_corpse_blow")
    public static void aKillingBlowCostsOnePartAndTheNextOneKills(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-blow");
            List<Item> parts = D4CSaintCorpse.parts();
            for (int i = 0; i < parts.size(); i++) {
                if (i % 2 == 0) {
                    helper.assertTrue(D4CCorpseEvents.absorb(player, new ItemStack(parts.get(i))).isEmpty(),
                            "setup: not taken in: " + parts.get(i));
                }
                else {
                    player.getInventory().setItem(i, new ItemStack(parts.get(i)));
                }
            }
            D4CCorpseEvents.scan(player);
            try {
                spendTheSpine(helper, player);
                float health = player.getHealth();
                float absorption = player.getAbsorptionAmount();
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive() && player.getHealth() == health
                                && player.getAbsorptionAmount() == absorption,
                        "the blow was not undone: health " + player.getHealth() + " of " + health + ", absorption "
                                + player.getAbsorptionAmount() + " of " + absorption);
                oneFell(helper, registry, player);

                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isDeadOrDying(), "one part less still held off a death");
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_standless_player")
    public static void aPlayerWithoutAStandSurvivesOneBlow(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-no-stand", HOLDER);
            try {
                carryAndSpendTheSpine(helper, registry, player);
                twoBlowsWithoutAStand(helper, registry, player);
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_standless_husk")
    public static void aHuskWithoutAStandSurvivesOneBlow(GameTestHelper helper) {
        enforced(helper, registry -> {
            var husk = helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
            try {
                D4CCorpseTestPlayers.giveWhole(helper, husk, null);
                helper.assertTrue(D4CSaintCorpse.absorbedAll(husk)
                        && D4CNpcCustody.countParts(husk) == D4CSaintCorpse.parts().size(), "setup: the husk did not take in every part");
                twoBlowsWithoutAStand(helper, registry, husk);
            }
            finally {
                clear(husk);
                husk.discard();
            }
        });
        helper.succeed();
    }

    private static void twoBlowsWithoutAStand(GameTestHelper helper, D4CCorpseRegistry registry, LivingEntity body) {
        body.setHealth(7.0F);
        helper.assertTrue(!StandSlots.holdsAnyStand(body) && !SaintCorpseHolders.isStandUserWithAll(body),
                "a body without a Stand counted as a Stand user");
        strike(body, body.damageSources().generic());
        helper.assertTrue(body.isAlive() && body.getHealth() == 7.0F && !StandSlots.holdsAnyStand(body),
                "the first blow left the Standless holder with " + body.getHealth() + " health");
        oneFell(helper, registry, body);
        strike(body, body.damageSources().generic());
        helper.assertTrue(body.isDeadOrDying(), "one part less still saved the Standless holder");
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_over_heaven")
    public static void aUserOfTheWorldOverHeavenDiesAndKeepsTheWholeCorpse(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-whole-twoh", HOLDER);
            var keep = player.level().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean before = keep.get();
            try {
                keep.set(false, player.server);
                // The saved Stand retains its id even when the optional add-on is absent from this server.
                CompoundTag saved = new CompoundTag();
                saved.putString("stand_type", D4CCompanionAwakening.TWOH.toString());
                var stand = StandInstance.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
                PowerClass.STAND.attachGet(player).setStandInstance(Optional.of(stand));
                var tokens = carryAndSpendTheSpine(helper, registry, player);
                helper.assertTrue(D4CWholeCorpse.holdsTheWorldOverHeaven(player) && !player.server.isHardcore()
                                && !D4CConfig.theWorldOverHeavenDropsParts(), "setup: the retention rule does not apply");
                strike(player, player.damageSources().generic());
                var kept = D4CCorpseEvents.corpseReturns(player);
                helper.assertTrue(player.isDeadOrDying() && fallen(player).isEmpty() && kept.size() == tokens.size(),
                        "The World Over Heaven: dead " + player.isDeadOrDying() + ", kept " + kept + ", fallen " + fallen(player));
                for (ItemStack part : kept) {
                    var entry = registry.entry(part.getItem());
                    helper.assertTrue(tokens.get(part.getItem()).equals(part.get(D4CSaintCorpse.TOKEN.get()))
                                    && registry.activeStack(part) && entry.holderKind() == HolderKind.PLAYER
                                    && player.getUUID().equals(entry.holder()),
                            "The World Over Heaven: a kept part is not theirs: " + part);
                }
            }
            finally {
                keep.set(before, player.server);
                clear(player);
            }
        });
        helper.succeed();
    }

    private static Map<Item, UUID> carryAndSpendTheSpine(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        var tokens = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 9);
        strike(player, player.damageSources().generic());
        helper.assertTrue(player.isAlive() && player.getHealth() == 1.0F && fallen(player).isEmpty()
                        && D4CCorpseTestPlayers.carriedParts(player) == tokens.size() && D4CSaintCorpse.hasWhole(player),
                "setup: the spine did not save the player with every part in the bag");
        return tokens;
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_full_bag")
    public static void aFullBagLosesOnePartAndNothingElse(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-full");
            var bag = player.getInventory().items;
            bag.replaceAll(empty -> new ItemStack(Items.COBBLESTONE, 64));
            int parts = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 9).size();
            D4CCorpseEvents.scan(player);
            try {
                spendTheSpine(helper, player);
                var before = bag.stream().map(ItemStack::getItem).toList();
                strike(player, player.damageSources().generic());
                oneFell(helper, registry, player);
                int changed = 0;
                for (int slot = 0; slot < bag.size(); slot++) {
                    if (!bag.get(slot).is(before.get(slot))) changed++;
                }
                helper.assertTrue(player.isAlive() && changed == 1 && D4CCorpseTestPlayers.carriedParts(player) == parts - 1
                                && D4CCorpseEvents.corpseReturns(player).isEmpty(),
                        "the other parts did not stay where they were: " + bag);
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_waiting")
    public static void thePartsThatWaitForRoomCount(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-waiting");
            var bag = player.getInventory().items;
            bag.replaceAll(empty -> new ItemStack(Items.COBBLESTONE, 64));
            int parts = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 9).size();
            D4CCorpseEvents.scan(player);
            try {
                spendTheSpine(helper, player);
                for (int slot = 9; slot < 9 + parts - 1; slot++) {
                    ItemStack part = bag.set(slot, new ItemStack(Items.COBBLESTONE, 64));
                    D4CCorpseEvents.keepUntilInventorySpace(player, part);
                }
                helper.assertTrue(D4CCorpseEvents.corpseReturns(player).size() == parts - 1
                        && SaintCorpseHolders.isStandUserWithAll(player), "the waiting parts did not count");
                ItemStack last = bag.set(9 + parts - 1, ItemStack.EMPTY);
                helper.assertTrue(!SaintCorpseHolders.isStandUserWithAll(player), "the waiting parts alone count as the whole corpse");
                bag.set(9 + parts - 1, last);
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive() && fallen(player).size() == 1
                        && !SaintCorpseHolders.isStandUserWithAll(player)
                        && D4CCorpseEvents.corpseReturns(player).size() + D4CCorpseTestPlayers.carriedParts(player) == parts - 1,
                        "the blow did not cost exactly one part");
            } finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_donkey")
    public static void theCorpseInATamedDonkeysChestCounts(GameTestHelper helper) {
        enforced(helper, registry -> {
            var owner = D4CCorpseTestPlayers.silent(helper, "d4c-pack", HOLDER);
            var donkey = helper.spawnWithNoFreeWill(EntityType.DONKEY, HOLDER);
            try {
                donkey.tameWithName(owner);
                donkey.getSlot(499).set(new ItemStack(Items.CHEST));
                PowerClass.STAND.attachGet(donkey).setStand(D4CAddon.D4C.get());
                int slot = 1;
                for (Item part : D4CSaintCorpse.parts()) donkey.getInventory().setItem(slot++, issued(helper, registry, owner, part));
                D4CCorpseStorage.beforeMobileSave(donkey);
                helper.assertTrue(D4CSaintCorpse.parts().stream().allMatch(part ->
                                registry.entry(part).holderKind() == HolderKind.CONTAINER)
                                && SaintCorpseHolders.isStandUserWithAll(donkey),
                        "the chest's registered corpse did not count for its carrier");
                helper.assertTrue(SaintCorpseHolders.dropOnePart(donkey) && fallen(donkey).size() == 1
                                && D4CNpcCustody.countParts(donkey) == D4CSaintCorpse.parts().size() - 1,
                        "the donkey did not keep the others");
            } finally {
                clear(donkey);
                donkey.discard();
            }
        });
        helper.succeed();
    }

    // Picked up with the mouse it is still theirs.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_cursor")
    public static void aPartOnTheCursorCounts(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-cursor");
            var menu = player.containerMenu;
            int heart = D4CSaintCorpse.parts().indexOf(D4CAddon.SAINT_CORPSE_HEART.get());
            D4CCorpseTestPlayers.issueWhole(helper, registry, player, 0);
            menu.setCarried(player.getInventory().removeItemNoUpdate(heart));
            try {
                spendTheSpine(helper, player);
                float health = player.getHealth();
                strike(player, player.damageSources().generic());
                helper.assertTrue(player.isAlive() && player.getHealth() == health,
                        "the whole corpse did not save its holder: health " + player.getHealth() + " of " + health);
                oneFell(helper, registry, player);
            }
            finally {
                menu.setCarried(ItemStack.EMPTY);
                clear(player);
            }
        });
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-eye");
            var menu = player.containerMenu;
            Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            ItemStack eye = issued(helper, registry, player, left);
            for (Item part : D4CSaintCorpse.parts()) {
                helper.assertTrue(part == left || D4CCorpseEvents.absorb(player, new ItemStack(part)).isEmpty(),
                        "setup: not taken in: " + part);
            }
            try {
                menu.setCarried(eye);
                helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(player), "the eye on the cursor does not count");
                menu.setCarried(ItemStack.EMPTY);
                helper.assertTrue(!SaintCorpseHolders.isStandUserWithAll(player), "the body alone counts as the whole corpse");
            }
            finally {
                menu.setCarried(ItemStack.EMPTY);
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_void")
    public static void theVoidKillsTheHolderToo(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-void");
            absorbWhole(helper, registry, player);
            try {
                spendTheSpine(helper, player);
                strike(player, player.damageSources().fellOutOfWorld());
                helper.assertTrue(player.isDeadOrDying(), "the corpse held off the void");
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_creature")
    public static void aCreatureWithAStandLosesAPartOfItsBody(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer owner = D4CCorpseTestPlayers.silent(helper, "d4c-whole-owner", new Vec3(4.5D, 2.0D, 1.5D));
            Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, HOLDER);
            wolf.tame(owner);
            PowerClass.STAND.attachGet(wolf).setStand(D4CAddon.D4C.get());
            try {
                for (Item part : D4CSaintCorpse.parts()) {
                    ItemStack stack = issued(helper, registry, owner, part);
                    owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    helper.assertTrue(D4CCompanions.absorb(owner, wolf, stack), "setup: the wolf did not take in " + part);
                }
                spendTheSpine(helper, wolf);
                strike(wolf, wolf.damageSources().generic());
                helper.assertTrue(wolf.isAlive(), "the wolf died with the whole corpse in it");
                oneFell(helper, registry, wolf);
                strike(wolf, wolf.damageSources().generic());
                helper.assertTrue(wolf.isDeadOrDying(), "one part less still held off the wolf's death");
            }
            finally {
                clear(wolf);
                wolf.discard();
            }
        });
        helper.succeed();
    }

    // What has to kill strikes and then calls the death itself for whoever is left alive (a fated death, King Crimson's
    // replay, Cheap Trick, Whitesnake's disc).
    @GameTest(template = "empty", batch = "d4c_whole_corpse_blow_and_death")
    public static void aBlowThatCallsTheDeathAfterItIsOneDeath(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer player = holder(helper, "d4c-whole-forced");
            absorbWhole(helper, registry, player);
            try {
                spendTheSpine(helper, player);
                float health = player.getHealth();
                DamageSource source = player.damageSources().generic();
                strike(player, source);
                player.setHealth(0.0F);
                player.die(source);
                helper.assertTrue(player.isAlive() && player.getHealth() == health,
                        "the death called after the blow was not undone with it: health " + player.getHealth());
                oneFell(helper, registry, player);
                strike(player, source);
                helper.assertTrue(player.isDeadOrDying(), "a second blow in the same tick counted as the first one");
            }
            finally {
                clear(player);
            }
        });
        helper.succeed();
    }

    // What the hand holds counts with the body, and only the one part is lost.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_in_hand")
    public static void aCreatureWithTheLastPartInItsHandLosesOnePart(GameTestHelper helper) {
        withOnePartInHand(helper, (registry, husk) -> losesOnePartAndDiesOfTheNextBlow(helper, registry, husk));
    }

    // A boss takes nothing in and has too few places on it for the whole. What it holds pays for one death as with anybody.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_boss")
    public static void aBossWithPartsInEveryPlaceIsNotWholeAndLosesOne(GameTestHelper helper) {
        enforced(helper, registry -> {
            Mob boss = helper.spawnWithNoFreeWill(EntityType.WARDEN, HOLDER);
            PowerClass.STAND.attachGet(boss).setStand(D4CAddon.D4C.get());
            try {
                helper.assertTrue(BossLikeEntities.is(boss), "setup: the warden is no boss");
                int held = 0;
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    ItemStack stack = registry.issueArchaeology(D4CSaintCorpse.parts().get(held++), helper.getLevel(), boss.blockPosition());
                    boss.setItemSlot(slot, stack);
                    helper.assertTrue(!D4CNpcCustody.absorb(boss, stack) && boss.getItemBySlot(slot) == stack,
                            "the boss took " + stack + " in");
                }
                helper.assertTrue(D4CNpcCustody.countParts(boss) == held && !SaintCorpseHolders.isStandUserWithAll(boss),
                        held + " parts on a boss count as " + D4CNpcCustody.countParts(boss) + " or as the whole corpse");
                strike(boss, boss.damageSources().generic());
                helper.assertTrue(boss.isAlive() && fallen(boss).size() == 1 && D4CNpcCustody.countParts(boss) == held - 1,
                        "the blow did not cost the boss one part: " + fallen(boss));
                strike(boss, boss.damageSources().generic());
                helper.assertTrue(boss.isDeadOrDying(), "a second part paid for the boss at once");
            }
            finally {
                clear(boss);
                boss.discard();
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_refused_drop")
    public static void aPartThatMayNotEnterTheWorldChangesNothing(GameTestHelper helper) {
        withOnePartInHand(helper, (registry, husk) -> {
            // after D4C has seen it join
            Consumer<EntityJoinLevelEvent> refuse = event -> {
                if (event.getEntity() instanceof ItemEntity drop && D4CSaintCorpse.isCorpse(drop.getItem())) {
                    event.setCanceled(true);
                }
            };
            ItemStack inHand = husk.getMainHandItem();
            ItemStack before = inHand.copy();
            var body = D4CSaintCorpse.absorbed(husk);
            List<CompoundTag> records = records(registry);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, EntityJoinLevelEvent.class, refuse);
            try {
                helper.assertTrue(!SaintCorpseHolders.dropOnePart(husk), "a part that may not fall was counted as fallen");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(refuse);
            }
            helper.assertTrue(fallen(husk).isEmpty() && husk.getMainHandItem() == inHand && ItemStack.matches(inHand, before)
                            && D4CSaintCorpse.absorbed(husk).equals(body) && SaintCorpseHolders.isStandUserWithAll(husk),
                    "the husk's corpse is not as it was: " + husk.getMainHandItem() + ", in the body "
                            + D4CSaintCorpse.absorbed(husk));
            helper.assertTrue(records(registry).equals(records), "the registry is not as it was: " + records(registry)
                    + " instead of " + records);
            losesOnePartAndDiesOfTheNextBlow(helper, registry, husk);
        });
    }

    private static void withOnePartInHand(GameTestHelper helper, BiConsumer<D4CCorpseRegistry, Mob> test) {
        enforced(helper, registry -> {
            Mob creature = helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
            PowerClass.STAND.attachGet(creature).setStand(D4CAddon.D4C.get());
            D4CCorpseTestPlayers.giveWhole(helper, creature, D4CAddon.SAINT_CORPSE_HEART.get());
            try {
                helper.assertTrue(creature.getMainHandItem().is(D4CAddon.SAINT_CORPSE_HEART.get())
                        && SaintCorpseHolders.isStandUserWithAll(creature), "setup: the part in its hand is not counted");
                test.accept(registry, creature);
            }
            finally {
                clear(creature);
                creature.discard();
            }
        });
        helper.succeed();
    }

    private static void losesOnePartAndDiesOfTheNextBlow(GameTestHelper helper, D4CCorpseRegistry registry, Mob creature) {
        strike(creature, creature.damageSources().generic());
        helper.assertTrue(creature.isAlive(), "it died with the whole corpse");
        oneFell(helper, registry, creature);
        strike(creature, creature.damageSources().generic());
        helper.assertTrue(creature.isDeadOrDying(), "one part less still held off its death");
    }

    private static List<CompoundTag> records(D4CCorpseRegistry registry) {
        return D4CSaintCorpse.parts().stream()
                .flatMap(item -> registry.instances(item).stream()).map(D4CCorpseRegistry.Entry::save).toList();
    }

    @GameTest(template = "empty", batch = "d4c_whole_corpse_taking")
    public static void nobodyTakesTheStandOfTheHolderNorAnythingOfIt(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer victim = holder(helper, "d4c-whole-robbed");
            ServerPlayer thief = D4CCorpseTestPlayers.silent(helper, "d4c-whole-thief", new Vec3(4.5D, 2.0D, 1.5D));
            PowerClass.STAND.attachGet(thief).setStand(ModStands.BOY_II_MAN.get());
            StandPower power = StandPower.get(victim);
            power.skipProgression();
            var taking = new TransitionContext(D4CAddon.id("whole_corpse_test"), thief);
            try {
                StolenRef before = BoyIIManTheft.pickStealable(victim);
                BoyIIManTheft.steal(thief, victim, before);
                List<String> stolen = List.of(String.valueOf(before));
                helper.assertTrue(before != null && BoyIIManTheft.lockedIds(victim).equals(stolen),
                        "setup: nothing was stolen before the corpse was whole");

                StolenRef later = BoyIIManTheft.pickStealable(victim);
                helper.assertTrue(later != null, "setup: nothing left to steal");
                absorbWhole(helper, registry, victim);
                BoyIIManTheft.steal(thief, victim, later);
                helper.assertTrue(BoyIIManTheft.heldRefs(thief).equals(List.of(before)),
                        "an ability was stolen from the holder: " + BoyIIManTheft.heldRefs(thief));
                helper.assertTrue(BoyIIManTheft.lockedIds(victim).isEmpty(), "the holder still goes without what was stolen");
                var kept = StandPowerTransitions.extract(power, D4CAddon.D4C.getId(), taking);
                helper.assertTrue(kept.status() == Status.VETOED && power.hasPower(),
                        "the holder's Stand was taken: " + kept.status());

                var less =new LinkedHashSet<>(D4CSaintCorpse.absorbed(victim));
                less.remove(D4CSaintCorpse.id(D4CSaintCorpse.parts().getFirst()));
                D4CSaintCorpse.setAbsorbed(victim, less);
                helper.assertTrue(BoyIIManTheft.lockedIds(victim).equals(stolen), "with one part less the theft does not tell again");
                var taken = StandPowerTransitions.extract(power, D4CAddon.D4C.getId(), taking);
                helper.assertTrue(taken.applied() && !power.hasPower(),
                        "with one part less the Stand could not be taken: " + taken.status());
            }
            finally {
                clear(victim);
            }
        });
        helper.succeed();
    }

    // As Whitesnake does it: without a word on who takes, in the middle of its user's ability.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_unnamed_taking")
    public static void nobodyTakesTheStandWithoutSayingWhoEither(GameTestHelper helper) {
        enforced(helper, registry -> {
            ServerPlayer victim = holder(helper, "d4c-whole-unnamed");
            ServerPlayer thief = D4CCorpseTestPlayers.silent(helper, "d4c-whole-taker", new Vec3(4.5D, 2.0D, 1.5D));
            StandPower power = StandPower.get(victim);
            Supplier<Status> taking = () -> StandPowerTransitions.extract(power, D4CAddon.D4C.getId()).status();
            try {
                absorbWhole(helper, registry, victim);
                Status taken = duringAbilityOf(thief, taking);
                Status exchanged = duringAbilityOf(thief, () -> StandPowerTransitions.replace(power, D4CAddon.D4C.getId(),
                        new StandInstance(ModStands.BOY_II_MAN.get())).status());
                helper.assertTrue(taken == Status.VETOED && exchanged == Status.VETOED
                                && power.getPowerType() == D4CAddon.D4C.get(),
                        "the holder's Stand was taken or exchanged: " + taken + ", " + exchanged);

                Status own = duringAbilityOf(victim, taking);
                helper.assertTrue(own == Status.APPLIED, "the holder cannot part with their own Stand: " + own);
                power.setStand(D4CAddon.D4C.get());
                var less =new LinkedHashSet<>(D4CSaintCorpse.absorbed(victim));
                less.remove(D4CSaintCorpse.id(D4CSaintCorpse.parts().getFirst()));
                D4CSaintCorpse.setAbsorbed(victim, less);
                Status later = duringAbilityOf(thief, taking);
                helper.assertTrue(later == Status.APPLIED && !power.hasPower(),
                        "with one part less the Stand could not be taken: " + later);
            }
            finally {
                clear(victim);
            }
        });
        helper.succeed();
    }

    private static Status duringAbilityOf(LivingEntity user, Supplier<Status> action) {
        Status[] result = new Status[1];
        PowerAbilityScope.run(user, PowerClass.STAND, D4CAddon.id("whole_corpse_test"), () -> result[0] = action.get());
        return result[0];
    }

    // Nobody can tell whose hand a dispenser is.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_dispenser")
    public static void aDispenserWithARemoverLeavesTheHolderTheirStand(GameTestHelper helper) {
        BlockPos dispenserAt = new BlockPos(0, 2, 1);
        enforced(helper, registry -> {
            ServerPlayer holder = holder(helper, "d4c-whole-dispenser");
            StandPower power = StandPower.get(holder);
            helper.setBlock(dispenserAt, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
            DispenserBlockEntity dispenser = helper.getBlockEntity(dispenserAt);
            Runnable shoot = () -> {
                dispenser.setItem(0, new ItemStack(ModItems.STAND_REMOVER_ONE_TIME.get()));
                helper.getBlockState(dispenserAt).tick(helper.getLevel(), helper.absolutePos(dispenserAt),
                        helper.getLevel().getRandom());
            };
            try {
                absorbWhole(helper, registry, holder);
                shoot.run();
                List<ItemEntity> removers = removers(helper);
                helper.assertTrue(power.hasPower() && removers.size() == 1 && dispenser.isEmpty(),
                        "the dispenser took the holder's Stand, or its remover did not simply fall out: " + removers);

                D4CSaintCorpse.setAbsorbed(holder, Set.of(D4CSaintCorpse.id(D4CSaintCorpse.parts().getFirst())));
                shoot.run();
                helper.assertTrue(!power.hasPower() && removers(helper).size() == 1,
                        "without the whole corpse the dispenser did not take the Stand");
            }
            finally {
                removers(helper).forEach(Entity::discard);
                clear(holder);
                helper.setBlock(dispenserAt, Blocks.AIR);
            }
        });
        helper.succeed();
    }

    private static List<ItemEntity> removers(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2.0D),
                drop -> drop.getItem().is(ModItems.STAND_REMOVER_ONE_TIME.get()));
    }

    // Asked by entity (the mark's owner) and by the owner's id (the minion's), the event's two questions.
    @GameTest(template = "empty", batch = "d4c_whole_corpse_disabler", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void aDisablerEndsNothingOfTheHolderUntilAPartIsGone(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, D4CWholeCorpseGameTests::disabler);
    }

    private static void disabler(GameTestHelper helper) {
        Vec3 centre = helper.absoluteVec(new Vec3(4.5D, 4.0D, 1.5D));
        try (var caster = new D4CGameTestScene(helper, "d4c-whole-caster", false, new Vec3(1.0D, 0.0D, 0.0D));
                var other = new D4CGameTestScene(helper, "d4c-whole-other", false, Vec3.ZERO)) {
            var inventory = other.owner.getInventory();
            D4CCorpseTestPlayers.giveWhole(other.owner, 0);
            other.owner.getPersistentData().putUUID(D4CGameTestScene.ANNIHILATION_TARGET, other.cow(Vec3.ZERO).getUUID());
            other.minion(new Vec3(0.0D, 0.0D, 1.0D));
            Entity minion = other.around(D4CMinionEntity.class).getFirst();

            StandNullificationEvent.post(caster.owner, centre, 2.0D, DISABLER);
            helper.assertTrue(!minion.isRemoved()
                            && other.owner.getPersistentData().hasUUID(D4CGameTestScene.ANNIHILATION_TARGET),
                    "the Stand of somebody with the whole corpse was nullified");

            inventory.setItem(0, ItemStack.EMPTY);
            StandNullificationEvent.post(caster.owner, centre, 2.0D, DISABLER);
            helper.assertTrue(minion.isRemoved()
                            && !other.owner.getPersistentData().hasUUID(D4CGameTestScene.ANNIHILATION_TARGET),
                    "with one part less the Disabler did not reach the same Stand");
        }
        helper.succeed();
    }

    private static ServerPlayer holder(GameTestHelper helper, String name) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, name, HOLDER);
        PowerClass.STAND.attachGet(player).setStand(D4CAddon.D4C.get());
        return player;
    }

    /** Whitesnake supplies its actual projectile. The second original keeps the holder whole after the hit. */
    public static void twoCorpses(GameTestHelper helper, ServerPlayer player, Runnable hit) {
        enforced(helper, registry -> {
            for (Item part : D4CSaintCorpse.parts()) {
                helper.assertTrue(registry.setLimit(part, 2), "setup: could not allow two originals of " + part);
            }
            int parts = D4CCorpseTestPlayers.issueWhole(helper, registry, player, 9).size();
            D4CCorpseTestPlayers.issueWhole(helper, registry, player, 9 + parts);
            D4CCorpseEvents.scan(player);
            spendTheSpine(helper, player);
            player.removeEffect(net.minecraft.world.effect.MobEffects.ABSORPTION);
            player.setAbsorptionAmount(0.0F);
            player.setHealth(1.0F);
            player.invulnerableTime = 0;
            // whoever comes from another test may have been saved a moment ago
            D4CDeathRescueGameTests.savedAgo(player, D4CConfig.rescueCooldownTicks());
            hit.run();
            helper.assertTrue(player.isAlive() && player.getHealth() == 1.0F && fallen(player).size() == 1
                            && D4CCorpseTestPlayers.carriedParts(player) == 2 * parts - 1
                            && SaintCorpseHolders.isStandUserWithAll(player),
                    "one disc spent more than one part or struck again through the second corpse");
        });
    }

    static ItemStack issued(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item part) {
        ItemStack stack = new ItemStack(part);
        helper.assertTrue(registry.allocateFromExternal(stack, player), "setup: not issued: " + part);
        return stack;
    }

    static void absorbWhole(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player) {
        for (Item part : D4CSaintCorpse.parts()) {
            helper.assertTrue(D4CCorpseEvents.absorb(player, issued(helper, registry, player, part)).isEmpty(),
                    "setup: not taken in: " + part);
        }
    }

    static void strike(LivingEntity body, DamageSource source) {
        body.invulnerableTime = 0;
        body.hurt(source, 1000.0F);
    }

    static void spendTheSpine(GameTestHelper helper, LivingEntity body) {
        helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(body), "setup: the parts are not counted");
        strike(body, body.damageSources().generic());
        helper.assertTrue(body.isAlive() && fallen(body).isEmpty() && SaintCorpseHolders.isStandUserWithAll(body),
                "the spine's rescue cost a part: " + fallen(body));
    }

    /** One part lies within two blocks and the registry knows it there, the others are still the body's. */
    static void oneFell(GameTestHelper helper, D4CCorpseRegistry registry, LivingEntity body) {
        List<ItemEntity> fallen = fallen(body);
        helper.assertTrue(fallen.size() == 1 && D4CSaintCorpse.isPart(fallen.getFirst().getItem().getItem()),
                "not one part fell, but " + fallen);
        ItemEntity drop = fallen.getFirst();
        double distance = drop.position().subtract(body.position()).horizontalDistance();
        helper.assertTrue(distance <= D4CWholeCorpse.FALL_RADIUS_BLOCKS, "the part fell " + distance + " blocks away");
        Item gone = drop.getItem().getItem();
        for (Item part : D4CSaintCorpse.parts()) {
            var entries = registry.instances(part);
            boolean fell = part == gone;
            HolderKind kind = fell ? HolderKind.ITEM_ENTITY
                    : body instanceof ServerPlayer ? HolderKind.PLAYER : HolderKind.NPC;
            Entity where = fell ? drop : body;
            helper.assertTrue(entries.size() == 1 && entries.getFirst().holderKind() == kind
                            && where.getUUID().equals(entries.getFirst().holder())
                            && !entries.getFirst().pendingConfirmation()
                            && D4CSaintCorpse.hasPart(body, D4CSaintCorpse.id(part)) != fell,
                    "the registry and the world disagree on " + part + ": " + entries.stream()
                            .map(entry -> entry.state() + " " + entry.holderKind() + " " + entry.holder()).toList());
        }
        helper.assertTrue(!SaintCorpseHolders.isStandUserWithAll(body), "one part less count as the whole corpse");
    }

    private static List<ItemEntity> fallen(LivingEntity body) {
        return body.level().getEntitiesOfClass(ItemEntity.class, body.getBoundingBox().inflate(4.0D),
                drop -> D4CSaintCorpse.isCorpse(drop.getItem()));
    }

    private static void clear(LivingEntity body) {
        fallen(body).forEach(Entity::discard);
        D4CSaintCorpse.setAbsorbed(body, Set.of());
    }
}
