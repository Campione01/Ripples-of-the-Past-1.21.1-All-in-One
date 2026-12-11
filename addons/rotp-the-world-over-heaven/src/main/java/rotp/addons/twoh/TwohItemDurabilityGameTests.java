package rotp.addons.twoh;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohItemDurability.Operation;
import rotp.addons.twoh.TwohItemDurability.Quote;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemDurabilityGameTests {
    private static final int DEFAULT_FACTOR = 10;

    private TwohItemDurabilityGameTests() {}

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void a53DurabilityAndUnbreakableUseCurrentLeftArmAndServerCap(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        int previousFactor = TwohConfig.value(TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR);
        boolean previousUnlocks = TwohConfig.value(TwohConfig.CORPSE_UNLOCKS);
        try {
            TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR.set(DEFAULT_FACTOR);
            TwohConfig.CORPSE_UNLOCKS.set(true);
            boolean restricted = TwohCorpseLimits.restrictionsEnabled();
            var iron = assertServerDurability(helper, player, restricted ? 250 : 2500, DEFAULT_FACTOR,
                    "The initial extra durability quote must clamp and price the effective bonus");
            helper.assertTrue(serverQuote(player, iron, Operation.UNBREAKABLE, 1).apply(iron) == Code.OK,
                    "The unbreakable limit must use inherent durability even after a bonus");
            helper.assertTrue(serverQuote(player, iron, Operation.DURABILITY, 0).apply(iron) == Code.OK
                            && iron.getMaxDamage() == 250,
                    "Zero extra durability must restore the prototype under corpse limits");

            var diamond = Items.DIAMOND_PICKAXE.getDefaultInstance();
            diamond.setDamageValue(37);
            diamond.enchant(enchantment(helper, Enchantments.VANISHING_CURSE), 1);
            helper.assertTrue(serverQuote(player, diamond, Operation.REPAIR, 0).apply(diamond) == Code.OK
                            && diamond.getDamageValue() == 0
                            && serverQuote(player, diamond, Operation.UNCURSE, 0).apply(diamond) == Code.OK
                            && !diamond.isEnchanted(),
                    "Repair and uncurse must remain available without corpse parts");

            if (restricted) {
                var arm = TwohCorpseLimits.part("left_arm");
                var refused = serverQuote(player, diamond, Operation.UNBREAKABLE, 1);
                helper.assertTrue(refused.code() == Code.CORPSE_PART_REQUIRED && refused.price().souls() == 0
                                && new TwohCorpseLimits.Requirement(arm, 0, false).equals(refused.need()),
                        "High inherent durability must report the left arm requirement without charging");
                helper.assertTrue(CorpsePower.hasD4cPublication(), "D4C must provide the held corpse publication");
                player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(arm)));
                player.tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                CorpsePower.refresh(player);
                helper.assertTrue(CorpsePower.partIds(player).contains(arm), "The fixture must publish the held left arm");
                assertServerDurability(helper, player, 2500, DEFAULT_FACTOR,
                        "The left arm must increase extra durability to +1000 percent");
            }
            helper.assertTrue(serverQuote(player, diamond, Operation.UNBREAKABLE, 1).apply(diamond) == Code.OK,
                    "Full limits must permit unbreakable on a high-durability item");

            TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR.set(3);
            assertServerDurability(helper, player, 750, 3,
                    "The configured server cap must still constrain the full durability limit");

            if (restricted) {
                player.getInventory().clearContent();
                player.tickCount = 40;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                CorpsePower.refresh(player);
                assertServerDurability(helper, player, 250, 3,
                        "Removing the arm must restore the initial durability limit");
                var off = serverQuote(player, diamond, Operation.UNBREAKABLE, 0);
                helper.assertTrue(off.price().souls() == 0 && off.apply(diamond) == Code.OK
                                && !diamond.has(DataComponents.UNBREAKABLE),
                        "Removing unbreakable must stay free after the left arm is lost");
                TwohConfig.CORPSE_UNLOCKS.set(false);
                assertServerDurability(helper, player, 750, 3,
                        "Disabling corpse limits must restore the full limit subject to the server cap");
            }
        } finally {
            TwohConfig.ITEM_EXTRA_DURABILITY_MAX_FACTOR.set(previousFactor);
            TwohConfig.CORPSE_UNLOCKS.set(previousUnlocks);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void b45DurabilityUsesDefaultMaxForReplacementAndPrice(GameTestHelper helper) {
        ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
        Component name = Component.literal("B45");
        pickaxe.set(DataComponents.CUSTOM_NAME, name);
        pickaxe.setDamageValue(37);

        int[] extras = {250, 1250, 2500, 250, 0};
        long[] prices = {48, 240, 480, 48, 1};
        for (int i = 0; i < extras.length; i++) {
            int extra = extras[i];
            ItemStack before = pickaxe.copy();
            Quote quote = quote(pickaxe, Operation.DURABILITY, extra);
            helper.assertTrue(ItemStack.matches(before, pickaxe), "A durability quote changed the target");
            helper.assertTrue(quote.code() == Code.OK && quote.price().souls() == prices[i],
                    "Extra " + extra + " should cost " + prices[i] + " souls, found " + quote.price().souls());
            helper.assertTrue(quote.apply(pickaxe) == Code.OK && pickaxe.getMaxDamage() == 250 + extra,
                    "Extra " + extra + " should replace the previous bonus");
            helper.assertTrue(pickaxe.getDamageValue() == 37 && name.equals(pickaxe.get(DataComponents.CUSTOM_NAME)),
                    "Durability changed wear or the custom name");
        }
        helper.assertTrue(pickaxe.getComponentsPatch().entrySet().stream()
                        .noneMatch(entry -> entry.getKey() == DataComponents.MAX_DAMAGE),
                "Zero must clear the maximum-damage patch and restore the item prototype");
        helper.assertTrue(quote(pickaxe, Operation.DURABILITY, 1).price().souls() == 1,
                "A small positive bonus should still cost one soul");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void b45DurabilityRejectsExtraAboveServerFactor(GameTestHelper helper) {
        ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
        helper.assertTrue(quote(pickaxe, Operation.DURABILITY, 2500).apply(pickaxe) == Code.OK,
                "The exact server cap should be accepted");
        for (int extra : new int[] {-1, 2501, Integer.MAX_VALUE}) {
            Quote refused = quote(pickaxe, Operation.DURABILITY, extra);
            helper.assertTrue(refused.code() == Code.WRONG_TARGET && refused.price().souls() == 0
                            && refused.apply(pickaxe) == Code.WRONG_TARGET && pickaxe.getMaxDamage() == 2750,
                    "Out-of-range bonus " + extra + " was accepted, charged, or written");
        }
        helper.assertTrue(TwohItemDurability.quote(pickaxe, Operation.DURABILITY, 251, 1,
                        OverwriteCost.DEFAULT, 1).code() == Code.WRONG_TARGET,
                "The cap must use the configured factor even after a previous bonus");
        helper.assertTrue(TwohItemDurability.quote(pickaxe, Operation.DURABILITY, 250, 1,
                        OverwriteCost.DEFAULT, 1).price().souls() == 480,
                "The price must use the same configured factor as the cap");
        ItemStack stick = Items.STICK.getDefaultInstance();
        helper.assertTrue(quote(stick, Operation.DURABILITY, 1).code() == Code.WRONG_TARGET,
                "A non-damageable item accepted a durability bonus");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void b45UnbreakableKeepsTablePriceAndDurabilityComponents(GameTestHelper helper) {
        ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
        pickaxe.setDamageValue(37);
        helper.assertTrue(quote(pickaxe, Operation.DURABILITY, 2500).apply(pickaxe) == Code.OK,
                "Could not establish the durability control");
        Quote on = quote(pickaxe, Operation.UNBREAKABLE, 1);
        helper.assertTrue(on.code() == Code.OK && on.price().souls() == 600
                        && on.apply(pickaxe) == Code.OK && pickaxe.has(DataComponents.UNBREAKABLE),
                "Unbreakable must put the vanilla component on the tool for the unchanged table price");
        Quote off = quote(pickaxe, Operation.UNBREAKABLE, 0);
        helper.assertTrue(off.code() == Code.OK && off.price().souls() == 0 && off.apply(pickaxe) == Code.OK
                        && !pickaxe.has(DataComponents.UNBREAKABLE),
                "Turning off unbreakable must remove the component");
        helper.assertTrue(pickaxe.getMaxDamage() == 2750 && pickaxe.getDamageValue() == 37,
                "Toggling unbreakable changed the durability bonus or wear");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void o22RepairAndUncurseChangeOnlyTheirVanillaComponents(GameTestHelper helper) {
        ItemStack pickaxe = Items.DIAMOND_PICKAXE.getDefaultInstance();
        pickaxe.setDamageValue(1000);
        pickaxe.set(DataComponents.REPAIR_COST, 9);
        Quote repair = quote(pickaxe, Operation.REPAIR, 0);
        helper.assertTrue(repair.code() == Code.OK && repair.price().souls() == 80
                        && repair.apply(pickaxe) == Code.OK && pickaxe.getDamageValue() == 0
                        && pickaxe.getOrDefault(DataComponents.REPAIR_COST, 0) == 9,
                "Repair should charge for missing durability and leave the anvil penalty alone");

        Holder<Enchantment> curse = enchantment(helper, Enchantments.VANISHING_CURSE);
        Holder<Enchantment> ordinary = enchantment(helper, Enchantments.UNBREAKING);
        assertUncurse(helper, pickaxe, DataComponents.ENCHANTMENTS, curse, ordinary);
        assertUncurse(helper, Items.ENCHANTED_BOOK.getDefaultInstance(), DataComponents.STORED_ENCHANTMENTS,
                curse, ordinary);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void a49StandProofRefusesEveryItemPropertyBeforeAndAfterQuote(GameTestHelper helper) {
        ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
        pickaxe.setDamageValue(25);
        pickaxe.enchant(enchantment(helper, Enchantments.VANISHING_CURSE), 1);
        ItemStack before = pickaxe.copy();
        for (Operation operation : Operation.values()) {
            int value = switch (operation) {
                case REPAIR, UNCURSE -> 0;
                case UNBREAKABLE -> 1;
                case DURABILITY -> 250;
            };
            Quote beforeTag = quote(pickaxe, operation, value);
            helper.assertTrue(beforeTag.code() == Code.OK, "The unprotected " + operation + " control failed");
            StandProofGameTests.withItemTag(StandProof.ITEMS, Items.IRON_PICKAXE, () -> {
                Quote refused = quote(pickaxe, operation, value);
                helper.assertTrue(refused.code() == Code.SPECIAL && refused.price().souls() == 0
                                && beforeTag.apply(pickaxe) == Code.SPECIAL && ItemStack.matches(before, pickaxe),
                        "StandProof did not guard " + operation + " at both quote and commit");
            });
        }
        StandProofGameTests.withItemTag(StandProof.ITEMS, Items.STICK, () ->
                helper.assertTrue(quote(Items.STICK.getDefaultInstance(), Operation.DURABILITY, -1).code() == Code.SPECIAL,
                        "StandProof must take precedence over item and magnitude validation"));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemDurability")
    public static void b45DurabilityQuoteFailsForReplacedOrChangedStack(GameTestHelper helper) {
        ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
        Quote quote = quote(pickaxe, Operation.DURABILITY, 250);
        ItemStack other = pickaxe.copy();
        helper.assertTrue(quote.apply(other) == Code.TARGET_LOST && other.getMaxDamage() == 250,
                "The quote wrote to a different stack");
        pickaxe.setDamageValue(1);
        helper.assertTrue(quote.apply(pickaxe) == Code.TARGET_LOST && pickaxe.getMaxDamage() == 250,
                "The quote wrote using stale target facts");
        quote = quote(pickaxe, Operation.DURABILITY, 250);
        helper.assertTrue(quote.apply(pickaxe) == Code.OK && quote.apply(pickaxe) == Code.TARGET_LOST,
                "A quote should commit only once");
        helper.succeed();
    }

    private static void assertUncurse(GameTestHelper helper, ItemStack item,
            DataComponentType<ItemEnchantments> component, Holder<Enchantment> curse, Holder<Enchantment> ordinary) {
        var enchants = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchants.set(curse, 1);
        enchants.set(ordinary, 3);
        item.set(component, enchants.toImmutable().withTooltip(false));
        Quote quote = quote(item, Operation.UNCURSE, 0);
        var rarity = OverwriteCost.ItemRarity.valueOf(item.getRarity().name());
        helper.assertTrue(quote.code() == Code.OK
                        && quote.price().souls() == OverwriteCost.DEFAULT.uncurseItem(rarity, 1).souls()
                        && quote.apply(item) == Code.OK,
                "Could not uncurse " + item);
        enchants.removeIf(curse::equals);
        helper.assertTrue(enchants.toImmutable().withTooltip(false).equals(item.get(component)),
                "Uncurse changed a non-curse enchantment or its tooltip settings");
    }

    private static Holder<Enchantment> enchantment(GameTestHelper helper, ResourceKey<Enchantment> key) {
        return helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
    }

    private static Quote quote(ItemStack stack, Operation operation, int value) {
        return TwohItemDurability.quote(stack, operation, value, DEFAULT_FACTOR, OverwriteCost.DEFAULT, 1);
    }

    private static Quote serverQuote(ServerPlayer player, ItemStack stack, Operation operation, int value) {
        return TwohItemDurability.quote(player, stack, operation, value, OverwriteCost.DEFAULT, 1);
    }

    private static ItemStack assertServerDurability(GameTestHelper helper, ServerPlayer player, int extra,
            int factor, String message) {
        var iron = Items.IRON_PICKAXE.getDefaultInstance();
        long price = TwohItemDurability.quote(iron, Operation.DURABILITY, extra, factor, OverwriteCost.DEFAULT, 1)
                .price().souls();
        var quote = serverQuote(player, iron, Operation.DURABILITY, 5000);
        helper.assertTrue(quote.price().souls() == price && quote.apply(iron) == Code.OK
                        && iron.getMaxDamage() == 250 + extra, message);
        return iron;
    }
}
