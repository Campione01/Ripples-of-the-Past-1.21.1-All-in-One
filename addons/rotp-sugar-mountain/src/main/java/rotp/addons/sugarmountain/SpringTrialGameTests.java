package rotp.addons.sugarmountain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.sugarmountain.client.SpringView;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.type.UsableInHand;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpringTrialGameTests {
    private SpringTrialGameTests() {}

    @GameTest(template = "empty", batch = "sugar_trade")
    public static void theTradeShowsOneDrinkAndKeepsTheFullQuote(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "Quoter");
        ServerPlayer buyer = visitor(h, "Drinks");
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND));
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE, 4));
            h.assertTrue(FairTrade.offer(debtor, buyer), "No offer for a stack of drinks");
            CompoundTag snapshot = new CompoundTag();
            snapshot.putUUID("Owner", buyer.getUUID());
            snapshot.put("Pact", buyer.getData(SpringTrial.PACT).copy());
            var view = rotp.addons.sugarmountain.client.SpringView.read(snapshot, buyer.registryAccess(), 0);
            h.assertTrue(view.pact().drink().getCount() == 1, "The card showed more than one drink");
            buyer.getMainHandItem().shrink(1);
            h.assertFalse(FairTrade.accept(buyer, pact(buyer)), "The held stack changed after the quote");
        } finally {
            SunsetLedger.spend(debtor, debtor.getMainHandItem());
            debtor.discard();
            buyer.discard();
        }
        h.succeed();
    }

    /** The seller may be in nobody's player list, hidden or gone by the time the buyer reads it: the offer says who it is. */
    @GameTest(template = "empty", batch = "sugar_trade")
    public static void theOfferItselfNamesItsSeller(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "Hidden");
        ServerPlayer buyer = visitor(h, "Reader");
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND));
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            h.assertTrue(FairTrade.offer(debtor, buyer), "No offer for a drink");
            CompoundTag snapshot = new CompoundTag();
            snapshot.putUUID("Owner", buyer.getUUID());
            snapshot.put("Pact", buyer.getData(SpringTrial.PACT).copy());
            SpringView.Pact read = SpringView.read(snapshot, h.getLevel().registryAccess(), 0).pact();
            h.assertTrue(read.partnerName() != null && read.partnerName().getString().equals("Hidden"),
                    "The offer the buyer's client gets does not say who sells: " + snapshot);
            snapshot.getCompound("Pact").remove(FairTrade.PARTNER_NAME);
            SpringView.Pact old = SpringView.read(snapshot, h.getLevel().registryAccess(), 0).pact();
            h.assertTrue(old != null && old.partnerName() == null && old.partner().equals(debtor.getUUID()),
                    "An offer saved before the name was written can no longer be read");
        } finally {
            SunsetLedger.spend(debtor, debtor.getMainHandItem());
            debtor.discard();
            buyer.discard();
        }
        h.succeed();
    }

    static ServerPlayer visitor(GameTestHelper h, String name) {
        return SpringPlayers.create(h, name, new Vec3(2.5, 2, 2.5));
    }

    static GlobalPos source(GameTestHelper h) {
        return GlobalPos.of(h.getLevel().dimension(), h.absolutePos(new BlockPos(2, 1, 2)));
    }

    /** The id a click on the visitor's open offering carries, or one that names nothing. */
    static UUID offering(ServerPlayer player) {
        CompoundTag tag = player.getExistingDataOrNull(SpringTrial.OFFER);
        return tag != null && tag.hasUUID("Id") ? tag.getUUID("Id") : UUID.randomUUID();
    }

    /** The id a click on the player's pending trade carries, or one that names nothing. */
    static UUID pact(ServerPlayer player) {
        CompoundTag tag = player.getExistingDataOrNull(SpringTrial.PACT);
        return tag != null && tag.hasUUID("Id") ? tag.getUUID("Id") : UUID.randomUUID();
    }

    static void answer(GameTestHelper h, ServerPlayer player, boolean portable, boolean honest) {
        ItemEntity drop = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.PAPER));
        drop.setThrower(player);
        h.getLevel().addFreshEntity(drop);
        SpringTrial.offer(h.getLevel(), source(h).pos(), drop, portable);
        int original = player.getData(SpringTrial.OFFER).getInt("Answer");
        h.assertTrue(drop.isRemoved() && SpringTrial.answer(player, honest ? original : 3 - original, offering(player))
                && !SpringTrial.answer(player, original, offering(player)), "The offering was lost or answered twice");
    }

    @GameTest(template = "empty", batch = "sugar_truth")
    public static void portableTruthRestoresPaperAndStampsOnlyTreasure(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Honest");
        try {
            answer(h, player, true, true);
            ItemStack treasure = player.getInventory().getItem(1);
            h.assertTrue(player.getMainHandItem().is(Items.PAPER) && !SunsetLedger.stamped(player.getMainHandItem())
                    && treasure.is(Items.EMERALD) && treasure.getCount() >= 3 && treasure.getCount() <= 5
                    && SunsetLedger.owned(player, treasure) && SunsetLedger.outstanding(player) == treasure.getCount(),
                    "A portable spring must give back the original, plus only the stamped upgrade");
            SunsetLedger.purchase(player, treasure, treasure.getCount(), ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_lie")
    public static void falseClaimCallsTheThorns(GameTestHelper h) {
        ServerPlayer liar = visitor(h, "Liar");
        try {
            answer(h, liar, false, false);
            h.assertTrue(!liar.isAlive() && SunsetLedger.outstanding(liar) == 0, "A false claim escaped the vines");
        } finally {
            liar.discard();
        }
        ServerPlayer newcomer = SpringPlayers.arriving(h, "Newcomer", new Vec3(2.5, 2, 2.5), packet -> {});
        try {
            answer(h, newcomer, false, false);
            SpringPlayers.settle(newcomer);
            EventHooks.firePlayerTickPost(newcomer);
            h.assertFalse(newcomer.isAlive(), "Whoever lied as they came into the world got away with it");
        } finally {
            newcomer.discard();
        }
        h.succeed();
    }

    // Owner #856, #881: an ordinary blow of 120 percent of all health, past armour and effects, that a totem does not hold off.
    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void theTreeTakesTheArmouredAndSparesTheCreative(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Armoured");
        ServerPlayer creative = visitor(h, "Creative");
        try {
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4));
            player.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(16);
            player.setAbsorptionAmount(16);
            h.assertTrue(player.getAbsorptionAmount() == 16, "Fixture: no absorption");
            sunsetOnPortable(h, player);
            h.assertFalse(player.isAlive(), "The tree left somebody alive: " + player.getHealth() + " health, "
                    + player.getAbsorptionAmount() + " absorption");

            creative.setGameMode(GameType.CREATIVE);
            sunsetOnPortable(h, creative);
            h.assertTrue(creative.isAlive() && SunsetLedger.outstanding(creative) == 0
                    && creative.getInventory().countItem(Items.DIAMOND) == 0, "The tree took somebody in creative mode");
        } finally {
            player.discard();
            creative.discard();
        }
        h.succeed();
    }

    /** The sunset over one unspent diamond of a portable spring, whose trial hangs no fruit that would outlast the test. */
    private static void sunsetOnPortable(GameTestHelper h, ServerPlayer player) {
        SunsetLedger.award(player, SunsetLedger.begin(player, source(h), false), new ItemStack(Items.DIAMOND));
        SunsetLedger.get(player.server).resolveTrial(player, SunsetLedger.nextDeadline(player));
    }

    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void aNullificationEndsTheContract(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Released");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND, 2));
            long due = SunsetLedger.nextDeadline(player);
            StandNullificationEvent.postContact(player, List.of(), SugarMountainAddon.id("test"));
            h.assertTrue(SunsetLedger.outstanding(player) == 2, "Mere contact ended the contract");
            StandNullificationEvent.post(player, player.position(), 5, SugarMountainAddon.id("test"));
            h.assertTrue(SunsetLedger.outstanding(player) == 0 && player.getInventory().countItem(Items.DIAMOND) == 0,
                    "The nullification left the contract or its goods");
            SunsetLedger.get(player.server).resolveTrial(player, due);
            h.assertTrue(player.isAlive() && SpringTrial.fruits(h.getLevel(), source(h).pos()) == 0,
                    "The tree still had a claim at sunset");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_toast")
    public static void aConsentingExchangeEndsOnlyAfterTheToast(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "Seller");
        ServerPlayer buyer = visitor(h, "Buyer");
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND, 4));
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            long deadline = SunsetLedger.nextDeadline(debtor);
            h.assertTrue(FairTrade.offer(debtor, buyer) && SunsetLedger.outstanding(debtor) == 4
                    && debtor.getMainHandItem().getCount() == 4, "Proposal moved goods before consent");
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            h.assertFalse(FairTrade.accept(buyer, pact(buyer)), "A substituted payment was accepted");
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            h.assertTrue(FairTrade.offer(debtor, buyer) && FairTrade.accept(buyer, pact(buyer))
                    && buyer.getMainHandItem().is(Items.DIAMOND) && !SunsetLedger.stamped(buyer.getMainHandItem())
                    && SunsetLedger.outstanding(debtor) == 1 && SunsetLedger.nextDeadline(debtor) == deadline,
                    "The seller must finish the drink under the same deadline");
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(debtor, debtor.getMainHandItem(), 0,
                    new ItemStack(Items.GLASS_BOTTLE)));
            h.assertTrue(SunsetLedger.outstanding(debtor) == 0, "A completed toast still owes the tree");
        } finally {
            debtor.discard();
            buyer.discard();
        }
        h.succeed();
    }

    // R775 review SM04: an answer named no offering, so a click on an older question answered a newer one.
    @GameTest(template = "empty", batch = "sugar_truth")
    public static void anAnswerBindsToItsQuestion(GameTestHelper h) {
        ServerPlayer player = visitor(h, "BoundAnswer");
        try {
            ItemEntity drop = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.PAPER));
            drop.setThrower(player);
            h.getLevel().addFreshEntity(drop);
            SpringTrial.offer(h.getLevel(), source(h).pos(), drop, true);
            UUID question = offering(player);
            int truthful = player.getData(SpringTrial.OFFER).getInt("Answer");
            h.assertTrue(!SpringTrial.answer(player, truthful, UUID.randomUUID()) && offering(player).equals(question),
                    "An answer for another question resolved the one open");
            h.assertTrue(SpringTrial.answer(player, truthful, question), "The open question refused its own answer");
            ItemStack treasure = player.getInventory().getItem(1);
            SunsetLedger.purchase(player, treasure, treasure.getCount(), ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM04: a trade decision named no pact, so a click on a replaced offer acted on its replacement.
    @GameTest(template = "empty", batch = "sugar_toast")
    public static void aTradeClickBindsToTheOfferShown(GameTestHelper h) {
        ServerPlayer seller = visitor(h, "ShownSeller");
        ServerPlayer rival = visitor(h, "RivalSeller");
        ServerPlayer buyer = visitor(h, "BoundBuyer");
        try {
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE, 2));
            SunsetLedger.grant(seller, source(h), new ItemStack(Items.DIAMOND, 2));
            SunsetLedger.grant(rival, source(h), new ItemStack(Items.EMERALD, 3));
            h.assertTrue(FairTrade.offer(seller, buyer), "Setup: the first offer was refused");
            UUID shown = pact(buyer);
            h.assertTrue(FairTrade.offer(rival, buyer) && !pact(buyer).equals(shown), "Setup: the rival did not replace it");
            UUID replacement = pact(buyer);
            h.assertTrue(!FairTrade.accept(buyer, shown) && !FairTrade.decline(buyer, shown)
                    && pact(buyer).equals(replacement) && SunsetLedger.outstanding(rival) == 3
                    && buyer.getMainHandItem().getCount() == 2, "A click on the replaced offer acted on its replacement");
            h.assertTrue(FairTrade.accept(buyer, replacement) && buyer.getInventory().countItem(Items.EMERALD) == 3,
                    "The offer on screen could not be accepted");
            SunsetLedger.purchase(rival, rival.getMainHandItem(), 1, ItemStack.EMPTY);
            SunsetLedger.purchase(seller, seller.getMainHandItem(), 2, ItemStack.EMPTY);
        } finally {
            seller.discard();
            rival.discard();
            buyer.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_violation")
    public static void aDiscardCannotPayTheLastApple(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "Discard");
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.APPLE, 2));
            ItemStack food = debtor.getMainHandItem();
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(debtor, food.copy(), 0, food.copyWithCount(1)));
            food.shrink(1);
            h.assertTrue(SunsetLedger.outstanding(debtor) == 1, "One apple cleared a stack");
            SunsetLedger.violate(debtor, food);
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(debtor, food, 0, ItemStack.EMPTY));
            long deadline = SunsetLedger.nextDeadline(debtor);
            h.assertTrue(deadline > 0, "Recovery after discarding erased the violation");
            SunsetLedger.get(debtor.server).resolveTrial(debtor, deadline);
            h.assertFalse(debtor.isAlive(), "The discarded payment escaped the sunset law");
        } finally {
            debtor.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_craft")
    public static void craftingCarriesAllNineNuggetsThroughQuickMove(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Crafter");
        try {
            var menu = player.inventoryMenu;
            menu.getSlot(1).set(new ItemStack(Items.IRON_INGOT));
            h.assertFalse(SunsetLedger.stamped(menu.getSlot(0).getItem()), "An ordinary recipe acquired a stamp");
            SunsetLedger.grant(player, source(h), new ItemStack(Items.IRON_INGOT, 2));
            long due = SunsetLedger.nextDeadline(player);
            menu.getSlot(1).set(player.getMainHandItem().split(1));
            h.assertTrue(SunsetLedger.owned(player, menu.getSlot(0).getItem()) && SunsetLedger.outstanding(player) == 2,
                    "A preview must carry the stamp without consuming the input");
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            ItemStack output = player.getInventory().items.stream().filter(s -> s.is(Items.IRON_NUGGET))
                    .findFirst().orElseThrow();
            h.assertTrue(output.getCount() == 9 && SunsetLedger.owned(player, output)
                    && output.get(SunsetLedger.STAMP.get()).getLong("Sunset") == due
                    && SunsetLedger.outstanding(player) == 10, "One ingot and nine stamped nuggets must remain");
            SunsetLedger.purchase(player, output, 9, ItemStack.EMPTY);
            SunsetLedger.purchase(player, player.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_craft")
    public static void aCraftedPickKeepsTheTrialUntilBarterAndConsumption(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Toolmaker");
        ServerPlayer buyer = visitor(h, "ToolBuyer");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND, 3));
            var grid = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(h.getLevel(), player.blockPosition()));
            for (int i = 1; i <= 3; i++) grid.getSlot(i).set(player.getMainHandItem().split(1));
            grid.getSlot(5).set(new ItemStack(Items.STICK));
            grid.getSlot(8).set(new ItemStack(Items.STICK));
            grid.clicked(0, 0, ClickType.PICKUP, player);
            ItemStack pick = grid.getCarried();
            h.assertTrue(pick.is(Items.DIAMOND_PICKAXE) && SunsetLedger.owned(player, pick)
                    && SunsetLedger.outstanding(player) == 1 && !player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE),
                    "Crafting three stamped diamonds cannot discharge the pick");
            grid.setCarried(ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, pick);
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            h.assertTrue(FairTrade.offer(player, buyer) && FairTrade.accept(buyer, pact(buyer))
                    && SunsetLedger.owned(player, player.getMainHandItem()) && SunsetLedger.outstanding(player) == 1,
                    "Barter must pass the pick's debt to the drink");
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, player.getMainHandItem(), 0,
                    new ItemStack(Items.GLASS_BOTTLE)));
            h.assertTrue(SunsetLedger.nextDeadline(player) == 0, "The drink was not credited");
        } finally {
            player.discard();
            buyer.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_gear")
    public static void enchantedToolOwesUntilDurabilityBreaks(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Gear");
        var dummy = h.spawn(net.minecraft.world.entity.EntityType.IRON_GOLEM, new BlockPos(3, 2, 2));
        try {
            // Efficiency keeps this enchanted tool's wear deterministic.
            ItemStack tool = new ItemStack(Items.IRON_AXE);
            tool.enchant(h.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 2);
            tool.setDamageValue(tool.getMaxDamage() - 2);
            SunsetLedger.grant(player, source(h), tool);
            ItemStack held = player.getMainHandItem();
            dummy.hurt(player.damageSources().playerAttack(player), 2.0F);
            held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
            h.assertTrue(held.isEnchanted() && SunsetLedger.owned(player, held) && SunsetLedger.outstanding(player) == 1,
                    "A hit or partial wear released an intact tool");
            held.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
            h.assertTrue(held.isEmpty() && SunsetLedger.nextDeadline(player) == 0, "A broken tool still owes the tree");
        } finally {
            dummy.discard();
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_warning")
    public static void barkRisesInTheLastMinuteAndStopsOnPayment(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Bark");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.APPLE));
            long due = SunsetLedger.nextDeadline(player);
            var start = SunsetLedger.warning(player, due - 1200, 100);
            var end = SunsetLedger.warning(player, due - 20, 180);
            h.assertTrue(SunsetLedger.warning(player, due - 1201, 100) == null && start != null && end != null
                    && end.flakes() > start.flakes() && end.height() > start.height() && start.creak() && !end.creak(),
                    "Expected rising bark and one creak per five seconds during the last minute");
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(player, player.getMainHandItem(), 0, ItemStack.EMPTY));
            h.assertTrue(SunsetLedger.warning(player, due - 1, 200) == null, "A clear ledger still warned the visitor");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void sunsetClaimsTheLastUnitAndReleasesFruit(GameTestHelper h) {
        ServerPlayer first = visitor(h, "Unspent");
        ServerPlayer next = visitor(h, "Successor");
        try {
            var ledger = SunsetLedger.get(first.server);
            SunsetLedger.grant(first, source(h), new ItemStack(Items.APPLE));
            long due = SunsetLedger.nextDeadline(first);
            h.assertTrue(SunsetLedger.sunset(1000) == 12000 && SunsetLedger.sunset(11000) == 17000,
                    "Incorrect sunset or dusk grace");
            ledger.resolveTrial(first, due - 1);
            h.assertTrue(first.isAlive(), "The tree claimed the player early");
            ledger.resolveTrial(first, due);
            h.assertTrue(!first.isAlive() && SpringTrial.fruits(h.getLevel(), source(h).pos()) == 1
                    && savedTree(h, source(h)), "An unspent reward must cause assimilation and death");
            SunsetLedger.grant(next, source(h), new ItemStack(Items.APPLE));
            NeoForge.EVENT_BUS.post(new LivingEntityUseItemEvent.Finish(next, next.getMainHandItem(), 0, ItemStack.EMPTY));
            h.assertTrue(SpringTrial.fruits(h.getLevel(), source(h).pos()) == 0, "The previous fruit was not released");
            // R775 review SM13: an emptied queue stayed in the saved ledger.
            h.assertTrue(!savedTree(h, source(h)), "A tree with no fruit left kept an empty queue in the save");
        } finally {
            first.discard();
            next.discard();
        }
        h.succeed();
    }

    // R775 review SM13: a portable spring has no fruit sockets, yet each failed trial there was saved as a fruit.
    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void aPortableSpringsFailureHangsNoFruit(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Wanderer");
        try {
            answer(h, player, true, true);
            long due = SunsetLedger.nextDeadline(player);
            SunsetLedger.get(player.server).resolveTrial(player, due);
            h.assertTrue(!player.isAlive() && SpringTrial.fruits(h.getLevel(), source(h).pos()) == 0
                    && !savedTree(h, source(h)), "A portable spring's failed trial was kept as a fruit");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    /** Whether the saved ledger lists a fruit queue at the spring, even an empty one. */
    static boolean savedTree(GameTestHelper h, GlobalPos spring) {
        CompoundTag saved = SunsetLedger.get(h.getLevel().getServer()).save(new CompoundTag(), h.getLevel().registryAccess());
        return saved.getList("Trees", Tag.TAG_COMPOUND).stream()
                .map(tree -> GlobalPos.CODEC.parse(NbtOps.INSTANCE, ((CompoundTag) tree).get("Source")).result())
                .anyMatch(pos -> pos.isPresent() && pos.get().equals(spring));
    }

    // R775 review SM02: an answer in flight when the visitor died removed the offering and gave the items to the dead
    // entity, which the respawned one does not inherit; the debt stayed.
    @GameTest(template = "empty", batch = "sugar_truth")
    public static void aDeadVisitorCannotAnswer(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Fallen");
        try {
            ItemEntity drop = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.PAPER));
            drop.setThrower(player);
            h.getLevel().addFreshEntity(drop);
            SpringTrial.offer(h.getLevel(), source(h).pos(), drop, true);
            player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
            h.assertTrue(!player.isAlive() && !SpringTrial.answer(player, 1, offering(player))
                    && !SpringTrial.answer(player, 2, offering(player))
                    && player.hasData(SpringTrial.OFFER) && SunsetLedger.outstanding(player) == 0,
                    "A dead visitor's answer spent the offering");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM05: three to five golden apples offered for three to five golden apples showed two equal choices.
    @GameTest(template = "empty", batch = "sugar_truth")
    public static void theTreasureNeverLooksLikeTheOffering(GameTestHelper h) {
        for (int count = 3; count <= 5; count++) {
            for (int draw = 0; draw < 40; draw++) {
                ItemStack apples = new ItemStack(Items.GOLDEN_APPLE, count);
                h.assertFalse(ItemStack.matches(apples, SpringTrial.upgrade(h.getLevel(), apples)),
                        count + " golden apples were offered two equal choices");
            }
        }
        h.succeed();
    }

    // R775 review SM07: a reward dropped into a spring rode out the sunset in the offering and came back after respawn.
    @GameTest(template = "empty", batch = "sugar_truth")
    public static void aRewardIsNotAnOffering(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Recycler");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND));
            ItemEntity drop = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(),
                    player.getMainHandItem().copy());
            drop.setThrower(player);
            h.getLevel().addFreshEntity(drop);
            SpringTrial.offer(h.getLevel(), source(h).pos(), drop, true);
            h.assertTrue(!player.hasData(SpringTrial.OFFER) && !drop.isRemoved(), "A stamped reward became an offering");
            drop.getItem().setCount(0);
            drop.discard();
            SunsetLedger.purchase(player, player.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    /** In the arms' mode of a Stand the click that offers a reward stays the player's. */
    @GameTest(template = "empty", batch = "sugar_trade")
    public static void theClickThatOffersAnExchangeIsKeptFromTheArms(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "ArmsSeller");
        ServerPlayer buyer = visitor(h, "ArmsBuyer");
        Wolf wolf = h.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(3, 2, 2));
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND));
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            assertClick(h, debtor, buyer, false, "without crouching");
            debtor.setShiftKeyDown(true);
            assertClick(h, debtor, wolf, false, "at a wolf that is no friend");
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            assertClick(h, debtor, buyer, false, "at somebody with no drink");
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE));
            assertClick(h, debtor, buyer, true, "at somebody with a drink");
            buyer.removeData(SpringTrial.PACT);
            SunsetLedger.spend(debtor, debtor.getMainHandItem());
            assertClick(h, debtor, buyer, false, "with a reward already paid for");
        } finally {
            debtor.discard();
            buyer.discard();
            wolf.discard();
        }
        h.succeed();
    }

    private static void assertClick(GameTestHelper h, ServerPlayer debtor, LivingEntity at, boolean offers, String how) {
        h.assertTrue(UsableInHand.takesRightClick(debtor, new EntityHitResult(at)) == offers,
                "The click " + how + (offers ? " went to the arms" : " was kept from the arms"));
        debtor.interactOn(at, InteractionHand.MAIN_HAND);
        h.assertTrue(at.hasData(SpringTrial.PACT) == offers, "The click " + how + (offers ? " offered nothing" : " made an offer"));
    }

    // R775 review SM06: a creature buyer dropped the unstamped payment at its feet for the seller to pick up.
    @GameTest(template = "empty", batch = "sugar_toast")
    public static void aCreatureBuyerKeepsThePayment(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "Launderer");
        Wolf wolf = h.spawn(EntityType.WOLF, new BlockPos(3, 2, 2));
        var scoreboard = h.getLevel().getScoreboard();
        var team = scoreboard.addPlayerTeam("sm06-" + debtor.getStringUUID().substring(0, 8));
        try {
            scoreboard.addPlayerToTeam(debtor.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(wolf.getScoreboardName(), team);
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND, 4));
            h.assertTrue(FairTrade.offer(debtor, wolf) && debtor.getMainHandItem().is(Items.HONEY_BOTTLE)
                    && SunsetLedger.outstanding(debtor) == 1, "Setup: the wolf did not buy the reward");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, wolf.getBoundingBox().inflate(4),
                    item -> item.getItem().is(Items.DIAMOND)).isEmpty(),
                    "A creature buyer dropped the payment for the seller to take back unstamped");
            SunsetLedger.purchase(debtor, debtor.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            scoreboard.removePlayerTeam(team);
            wolf.discard();
            debtor.discard();
        }
        h.succeed();
    }

    // R775 review sugar-mountain N1: a buyer with no room got the payment dropped at its feet, where the seller could
    // take it back unstamped.
    @GameTest(template = "empty", batch = "sugar_toast")
    public static void aBuyerWithNoRoomIsNotSold(GameTestHelper h) {
        ServerPlayer debtor = visitor(h, "FullSeller");
        ServerPlayer buyer = visitor(h, "FullBuyer");
        try {
            SunsetLedger.grant(debtor, source(h), new ItemStack(Items.DIAMOND, 4));
            for (int i = 0; i < buyer.getInventory().items.size(); i++) {
                buyer.getInventory().items.set(i, new ItemStack(Items.COBBLESTONE, 64));
            }
            buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HONEY_BOTTLE, 2));
            h.assertTrue(FairTrade.offer(debtor, buyer), "Setup: the offer was refused");
            h.assertFalse(FairTrade.accept(buyer, pact(buyer)), "A buyer with no room was sold a payment that falls to the ground");
            h.assertTrue(SunsetLedger.owned(debtor, debtor.getMainHandItem()) && SunsetLedger.outstanding(debtor) == 4
                    && buyer.getMainHandItem().getCount() == 2, "A refused trade moved goods");
            buyer.getInventory().items.set(9, ItemStack.EMPTY);
            h.assertTrue(FairTrade.offer(debtor, buyer) && FairTrade.accept(buyer, pact(buyer))
                    && buyer.getInventory().countItem(Items.DIAMOND) == 4, "With room the trade must go through");
            SunsetLedger.purchase(debtor, debtor.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            debtor.discard();
            buyer.discard();
        }
        h.succeed();
    }

    // R775 review sugar-mountain N2: the sunset emptied only the inventory, so a reward on the cursor or in the
    // crafting grid was dropped by the closing menu after the death and picked up again.
    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void theSunsetTakesTheCursorAndTheGrid(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Cursor");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.APPLE, 2));
            player.inventoryMenu.getSlot(1).set(player.getMainHandItem().split(1));
            player.containerMenu.setCarried(player.getMainHandItem().split(1));
            SunsetLedger.get(player.server).resolveTrial(player, SunsetLedger.nextDeadline(player));
            h.assertTrue(!player.isAlive() && player.containerMenu.getCarried().isEmpty()
                    && player.inventoryMenu.getSlot(1).getItem().isEmpty()
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8),
                            item -> item.getItem().is(Items.APPLE)).isEmpty(),
                    "A reward on the cursor or in the crafting grid escaped the sunset");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review sugar-mountain N3: a trial whose last rewards went into another trial's recipe closed silently,
    // without the fruit, the effect and the message a spent trial gives.
    @GameTest(template = "empty", batch = "sugar_craft")
    public static void aTrialSpentInAnotherTrialsRecipeIsSettled(GameTestHelper h) {
        ServerPlayer player = visitor(h, "TwoTrials");
        try {
            var grid = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(h.getLevel(), player.blockPosition()));
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND));
            grid.getSlot(1).set(player.getMainHandItem().split(1));
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND, 3));
            for (int slot : new int[] { 3, 4, 6 }) grid.getSlot(slot).set(player.getMainHandItem().split(1));
            grid.clicked(0, 0, ClickType.PICKUP, player);
            ItemStack boots = grid.getCarried();
            h.assertTrue(boots.is(Items.DIAMOND_BOOTS) && SunsetLedger.owned(player, boots)
                    && SunsetLedger.outstanding(player) == 1
                    && player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE),
                    "A trial whose rewards were all spent in a recipe closed without being settled");
            grid.setCarried(ItemStack.EMPTY);
            SunsetLedger.purchase(player, boots, 1, ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM08: an anvil repair or an armor trim consumed rewards the ledger kept counting, so no remaining item
    // could pay the debt and the trial failed at sunset.
    @GameTest(template = "empty", batch = "sugar_craft")
    public static void workstationsSpendTheRewardsTheyConsume(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Smith");
        try {
            player.giveExperienceLevels(30);
            SunsetLedger.grant(player, source(h), new ItemStack(Items.DIAMOND, 3));
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.setDamageValue(sword.getMaxDamage() / 2);
            AnvilMenu anvil = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.NULL);
            anvil.getSlot(0).set(sword);
            anvil.getSlot(1).set(player.getMainHandItem().split(3));
            anvil.clicked(2, 0, ClickType.PICKUP, player);
            h.assertTrue(anvil.getCarried().is(Items.DIAMOND_SWORD) && anvil.getSlot(1).getItem().getCount() == 1
                    && SunsetLedger.outstanding(player) == 1, "An anvil repair consumed rewards the ledger kept counting");
            anvil.setCarried(ItemStack.EMPTY);
            SmithingMenu smithing = new SmithingMenu(2, player.getInventory(), ContainerLevelAccess.NULL);
            smithing.getSlot(0).set(new ItemStack(Items.COAST_ARMOR_TRIM_SMITHING_TEMPLATE));
            smithing.getSlot(1).set(new ItemStack(Items.IRON_CHESTPLATE));
            smithing.getSlot(2).set(anvil.getSlot(1).getItem().split(1));
            smithing.clicked(3, 0, ClickType.PICKUP, player);
            h.assertTrue(smithing.getCarried().has(DataComponents.TRIM) && SunsetLedger.outstanding(player) == 0
                    && player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE),
                    "A trim's material was a reward the ledger kept counting");
            smithing.setCarried(ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM08: a beacon payment consumed a reward the ledger kept counting.
    @GameTest(template = "empty", batch = "sugar_craft")
    public static void aBeaconPaymentSpendsTheReward(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Beacon");
        try {
            SunsetLedger.grant(player, source(h), new ItemStack(Items.IRON_INGOT, 2));
            BeaconMenu beacon = new BeaconMenu(1, player.getInventory(), new SimpleContainerData(3), ContainerLevelAccess.NULL);
            beacon.getSlot(0).set(player.getMainHandItem().split(1));
            beacon.updateEffects(Optional.of(MobEffects.MOVEMENT_SPEED), Optional.empty());
            h.assertTrue(beacon.getSlot(0).getItem().isEmpty() && SunsetLedger.outstanding(player) == 1,
                    "A beacon payment consumed a reward the ledger kept counting");
            SunsetLedger.purchase(player, player.getMainHandItem(), 1, ItemStack.EMPTY);
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM01: the offering is saved with the player; an item removed from the game since reads as an empty
    // stack, which the ledger snapshot cannot encode, so every login threw.
    @GameTest(template = "empty", batch = "sugar_truth")
    public static void anOfferingThatNoLongerReadsIsDroppedAtLogin(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Returning");
        try {
            CompoundTag offer = new CompoundTag();
            offer.put("Source", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, source(h)).getOrThrow());
            offer.put("Original", new ItemStack(Items.PAPER).save(h.getLevel().registryAccess()));
            CompoundTag removed = new CompoundTag();
            removed.putString("id", "rotp_sugarmountain:removed_since");
            removed.putInt("count", 4);
            offer.put("Treasure", removed);
            offer.putInt("Answer", 1);
            offer.putBoolean("Portable", true);
            player.setData(SpringTrial.OFFER, offer);
            SpringTrial.login(new PlayerEvent.PlayerLoggedInEvent(player));
            h.assertTrue(!player.hasData(SpringTrial.OFFER) && player.getMainHandItem().is(Items.PAPER),
                    "An offering that no longer reads must be dropped at login, its original given back");
            h.assertFalse(SpringTrial.answer(player, 1, offering(player)), "A dropped offering was still answered");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    // R775 review SM03: a stamp is an open compound; one without a readable Owner or Trial (a command or an edited
    // client can make it) threw in every read, the sunset's assimilation on the server tick included.
    @GameTest(template = "empty", batch = "sugar_assimilation")
    public static void aStampWithoutItsTrialIsNotRead(GameTestHelper h) {
        ServerPlayer player = visitor(h, "Forged");
        ServerPlayer other = visitor(h, "Creditor");
        try {
            ItemStack blank = new ItemStack(Items.APPLE);
            CompoundTag partial = new CompoundTag();
            partial.putLong("Sunset", 1);
            blank.set(SunsetLedger.STAMP.get(), partial);
            SunsetLedger.grant(other, source(h), new ItemStack(Items.BREAD));
            ItemStack borrowed = new ItemStack(Items.APPLE);
            CompoundTag forged = other.getMainHandItem().get(SunsetLedger.STAMP.get()).copy();
            forged.putUUID("Owner", player.getUUID());
            borrowed.set(SunsetLedger.STAMP.get(), forged);
            h.assertFalse(SunsetLedger.owned(player, blank), "A stamp without its trial was owned");
            h.assertFalse(SunsetLedger.owned(player, borrowed), "A stamp naming another visitor's trial was owned");
            SunsetLedger.violate(player, blank);
            SunsetLedger.grant(player, source(h), new ItemStack(Items.APPLE));
            player.getInventory().add(blank);
            long due = SunsetLedger.nextDeadline(player);
            SunsetLedger.get(player.server).resolveTrial(player, due);
            h.assertFalse(player.isAlive(), "The sunset did not reach a visitor holding a stamp without its trial");
            h.assertTrue(SunsetLedger.outstanding(other) == 1, "Another visitor's debt changed");
        } finally {
            player.discard();
            other.discard();
        }
        h.succeed();
    }
}
