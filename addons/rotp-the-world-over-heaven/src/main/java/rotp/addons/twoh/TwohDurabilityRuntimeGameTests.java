package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDurabilityRuntimeGameTests {
    private static final TargetRef MAIN_HAND = new TargetRef(TargetKind.HELD_MAIN, -1);

    private TwohDurabilityRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53DurabilityWritePricesAndEditsTheStackHeldAtPress(GameTestHelper helper) {
        var book = new Book(helper);
        var player = book.player;
        var original = new ItemStack(Items.DIAMOND_PICKAXE);
        var replacement = new ItemStack(Items.IRON_PICKAXE);
        replacement.set(DataComponents.RARITY, Rarity.EPIC);
        player.setItemInHand(InteractionHand.MAIN_HAND, original);
        var definitions = OverwriteDefinitions.current();
        var id = TheWorldOverHeavenAddon.id("item_durability");
        int originalMax = original.getMaxDamage();
        int base = replacement.getMaxDamage();
        int requested = 3 * base;
        var operation = new Operation(definitions.indexOf(id), TargetMode.HELD_MAIN, requested, -1, -1, false, null, -1);
        var fields = new ItemEdit("durability", List.of(), 0, false, false, requested, false, false);
        var costs = new OverwriteCost(definitions.tuning());
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER);
        var nonce = book.open();
        var preview = book.quote(nonce, operation);
        long originalQuote = TwohItemDurability.quote(player, original, TwohItemDurability.Operation.DURABILITY,
                requested, costs, multiplier).price().souls();
        helper.assertTrue(preview.status() == Code.OK && preview.souls() == originalQuote,
                "A53 the page did not quote the original held stack: " + preview);

        player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
        long quoted = TwohItemDurability.quote(player, replacement, TwohItemDurability.Operation.DURABILITY,
                requested, costs, multiplier).price().souls();
        helper.assertTrue(quoted > originalQuote, "The replacement must cost more than the previewed stack");
        TwohSoulEnergy.set(player, quoted - 1);
        var refusal = book.write(nonce, operation, fields, ResultCode.NO_SOULS);
        helper.assertTrue(refusal.number() != null && refusal.number() == quoted
                        && TwohSoulEnergy.get(player) == quoted - 1 && player.getMainHandItem() == replacement
                        && replacement.getMaxDamage() == base && original.getMaxDamage() == originalMax,
                "A53 a short balance must report the live price and leave both stacks and the balance intact");

        long balance = quoted + 100;
        TwohSoulEnergy.set(player, balance);
        book.write(nonce, operation, fields, ResultCode.SUCCESS);
        int expectedExtra = TwohCorpseLimits.restrictionsEnabled() ? base : requested;
        helper.assertTrue(TwohSoulEnergy.get(player) == balance - quoted && original.getMaxDamage() == originalMax
                        && player.getMainHandItem().is(Items.IRON_PICKAXE)
                        && player.getMainHandItem().getMaxDamage() == base + expectedExtra,
                "A53 the press must write and price the live stack's effective durability bonus");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53RegistryEnchantmentKeepsGrantedStackAndUsesTheArmGrade(GameTestHelper helper) {
        var book = new Book(helper);
        var player = book.player;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        TwohSoulEnergy.set(player, 1_000_000L);
        var definitions = OverwriteDefinitions.current();
        var nonce = book.open();
        var aura = new Operation(definitions.indexOf(TheWorldOverHeavenAddon.id("item_aura")),
                TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1);
        var speed = new ItemEdit("aura", List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 3)),
                200, false, false, 0, false, false);
        book.write(nonce, aura, speed, ResultCode.SUCCESS);
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        var writtenAura = ItemProperties.aura(player.getMainHandItem());
        helper.assertTrue(writtenAura.isPresent() && writtenAura.get().effects().getFirst().level() == (restricted ? 1 : 3),
                "A53 the written aura did not clamp to the current item grade");

        var enchants = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var sharpness = enchants.getHolder(ResourceLocation.withDefaultNamespace("sharpness")).orElseThrow();
        var id = TheWorldOverHeavenAddon.id("item_enchant");
        var overwrite = new Operation(definitions.indexOf(id), TargetMode.HELD_MAIN, 15, -1,
                enchants.getId(sharpness.value()), false, null, -1);
        book.write(nonce, overwrite, null, ResultCode.SUCCESS);
        int base = restricted ? sharpness.value().getMaxLevel() : 15;
        helper.assertTrue(player.getMainHandItem().getEnchantments().getLevel(sharpness) == base
                        && ItemProperties.aura(player.getMainHandItem()).isPresent(),
                "A53 raw registry write ignored the enchantment grade or removed the held aura");

        if (restricted && CorpsePower.hasD4cPublication()) {
            var part = TwohCorpseLimits.part("left_arm");
            player.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(part)));
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            CorpsePower.refresh(player);
            helper.assertTrue(CorpsePower.partIds(player).contains(part), "A53 enchantment fixture did not publish the arm");
            book.write(nonce, overwrite, null, ResultCode.SUCCESS);
            helper.assertTrue(player.getMainHandItem().getEnchantments().getLevel(sharpness) == 10,
                    "A53 left arm did not raise the enchantment limit to ten");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53NeverConsumedWritesTheEffectiveChanceAndKeepsItAfterPartLoss(GameTestHelper helper) {
        var book = new Book(helper);
        var player = book.player;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ARROW));
        TwohSoulEnergy.set(player, 1_000_000);
        var nonce = book.open();
        var id = TheWorldOverHeavenAddon.id("item_never_consumed");
        var op = new Operation(OverwriteDefinitions.current().indexOf(id), TargetMode.HELD_MAIN,
                1, -1, -1, false, null, -1);
        book.write(nonce, op, null, ResultCode.SUCCESS);
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        var component = NeverConsumed.TYPE.get();
        var initial = player.getMainHandItem().get(component);
        helper.assertTrue(initial != null && initial.preserveChance() == (restricted ? 0.5 : 1.0),
                "A53 never-consumed did not write the effective base chance");
        if (restricted && CorpsePower.hasD4cPublication()) {
            var arm = TwohCorpseLimits.part("left_arm");
            player.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(arm)));
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            CorpsePower.refresh(player);
            book.write(nonce, op, null, ResultCode.SUCCESS);
            player.getInventory().setItem(1, ItemStack.EMPTY);
            player.tickCount = 40;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            CorpsePower.refresh(player);
            helper.assertTrue(!CorpsePower.partIds(player).contains(arm)
                            && player.getMainHandItem().get(component).preserveChance() == 1.0,
                    "A53 the written preservation grade did not survive loss of the arm");
        }
        helper.succeed();
    }

    static final class Book {
        final GameTestHelper helper;
        final TwohMockPlayer player;
        final List<OverwriteChargeV2Payload> results = new ArrayList<>();
        final List<OverwriteQuotes.Reply> quotes = new ArrayList<>();

        Book(GameTestHelper helper) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    if (custom.payload() instanceof OverwriteChargeV2Payload result) results.add(result);
                    if (custom.payload() instanceof OverwriteQuotes.Reply quote) quotes.add(quote);
                }
            });
            var connection = player.connection.getConnection();
            NetworkRegistry.configureMockConnection(connection);
            NetworkRegistry.onMinecraftRegister(connection, Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "A53 item fixture could not summon TWOH");
        }

        SessionNonce open() {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "A53 could not open the item page");
            return TwohOverwriteRuntime.state(player).session.nonce();
        }

        OverwriteQuotes.Quote quote(SessionNonce nonce, Operation operation) {
            var request = new OverwriteQuotes.Request(nonce, 1, List.of(new OverwriteQuotes.Selection(MAIN_HAND, operation)));
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(request));
            helper.assertTrue(quotes.size() == 1, "A53 the held-item preview did not reply");
            return quotes.getFirst().quotes().getFirst();
        }

        /** The price of every change of the item editor at once. */
        OverwriteQuotes.Quote quote(SessionNonce nonce, Operation operation, ItemEdit edit) {
            int before = quotes.size();
            var request = new OverwriteQuotes.Request(nonce, before + 1,
                    List.of(new OverwriteQuotes.Selection(MAIN_HAND, operation, edit)));
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(request));
            helper.assertTrue(quotes.size() == before + 1, "The item editor's price did not come");
            return quotes.getLast().quotes().getFirst();
        }

        ChargeResult write(SessionNonce nonce, Operation operation, @Nullable ItemEdit edit, ResultCode expected) {
            var result = press(nonce, operation, edit);
            helper.assertTrue(result.code() == expected, "A53 expected " + expected + " for the held item: " + result);
            return result;
        }

        ChargeResult press(SessionNonce nonce, Operation operation, @Nullable ItemEdit edit) {
            return press(nonce, operation, edit, -1);
        }

        ChargeResult press(SessionNonce nonce, Operation operation, @Nullable ItemEdit edit, long shownTotal) {
            int before = results.size();
            var request = new Arm(nonce, MAIN_HAND, operation, -1, List.of(), edit).withShownTotal(shownTotal);
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(request));
            helper.assertTrue(results.size() == before + 1, "A53 pressing Write must return one immediate result: " + operation);
            var end = results.getLast();
            helper.assertTrue(end.phase() == ChargePhase.END && end.requiredTicks() == 0 && end.results().size() == 1,
                    "A53 the held-item press started a charge or returned no row result: " + end);
            var result = end.results().getFirst();
            helper.assertTrue(result.target().target().equals(MAIN_HAND), "A53 the result names another target: " + result);
            return result;
        }
    }
}
