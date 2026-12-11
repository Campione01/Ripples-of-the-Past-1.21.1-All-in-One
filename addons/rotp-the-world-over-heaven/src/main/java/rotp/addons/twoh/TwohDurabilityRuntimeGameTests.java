package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDurabilityRuntimeGameTests {
    private TwohDurabilityRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53DurabilityArmLocksTheStackAndChargesOnlyEffectiveBonus(GameTestHelper helper) {
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge) {
                charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "A53 durability fixture could not summon TWOH");
        var runtime = new TwohOverwriteRuntime();
        var original = new ItemStack(Items.IRON_PICKAXE);
        player.setItemInHand(InteractionHand.MAIN_HAND, original);
        var definitions = OverwriteDefinitions.current();
        var id = TheWorldOverHeavenAddon.id("item_durability");
        var operation = new Operation(definitions.indexOf(id), TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1);
        var target = new TargetRef(TargetKind.HELD_MAIN, -1);
        int base = original.getMaxDamage();
        int requested = 3 * base;
        var fields = new ItemEdit("durability", List.of(), 0, false, false, requested, false, false);
        long quoted = TwohItemDurability.quote(player, original, TwohItemDurability.Operation.DURABILITY, requested,
                new OverwriteCost(definitions.tuning()), TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).price().souls();
        long balance = quoted + 100;
        TwohSoulEnergy.set(player, balance);

        arm(helper, runtime, player, target, operation, fields);
        helper.assertTrue(charges.getLast().cost() == quoted, "A53 durability preview priced the raw request");
        var identicalReplacement = original.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, identicalReplacement);
        release(helper, runtime, player, charges.getLast());
        helper.assertTrue(charges.getLast().results().getFirst().code() == ResultCode.TARGET_LOST
                        && TwohSoulEnergy.get(player) == balance && identicalReplacement.getMaxDamage() == base,
                "A53 a replacement stack was edited even though it was not the armed stack");

        arm(helper, runtime, player, target, operation, fields);
        release(helper, runtime, player, charges.getLast());
        int expectedExtra = TwohCorpseLimits.restrictionsEnabled() ? base : requested;
        helper.assertTrue(charges.getLast().results().getFirst().code() == ResultCode.SUCCESS
                        && TwohSoulEnergy.get(player) == balance - quoted
                        && player.getMainHandItem().getMaxDamage() == base + expectedExtra,
                "A53 did not apply and price the same limited durability bonus. Result="
                        + charges.getLast().results() + " balance=" + TwohSoulEnergy.get(player)
                        + " expected=" + (balance - quoted) + " maximum=" + player.getMainHandItem().getMaxDamage()
                        + " expected=" + (base + expectedExtra));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53RegistryEnchantmentKeepsGrantedStackAndUsesTheArmGrade(GameTestHelper helper) {
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge) {
                charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "A53 enchantment fixture could not summon TWOH");
        var runtime = new TwohOverwriteRuntime();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        TwohSoulEnergy.set(player, 1_000_000L);
        var definitions = OverwriteDefinitions.current();
        var target = new TargetRef(TargetKind.HELD_MAIN, -1);
        var aura = new Operation(definitions.indexOf(TheWorldOverHeavenAddon.id("item_aura")),
                TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1);
        var speed = new ItemEdit("aura", List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 3)),
                200, false, false, 0, false, false);
        arm(helper, runtime, player, target, aura, speed);
        release(helper, runtime, player, charges.getLast());
        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        var writtenAura = ItemProperties.aura(player.getMainHandItem());
        helper.assertTrue(writtenAura.isPresent() && writtenAura.get().effects().getFirst().level() == (restricted ? 1 : 3),
                "A53 the written aura did not clamp to the current item grade");

        var enchants = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var sharpness = enchants.getHolder(ResourceLocation.withDefaultNamespace("sharpness")).orElseThrow();
        var id = TheWorldOverHeavenAddon.id("item_enchant");
        var overwrite = new Operation(definitions.indexOf(id), TargetMode.HELD_MAIN, 15, -1,
                enchants.getId(sharpness.value()), false, null, -1);
        arm(helper, runtime, player, target, overwrite, null);
        release(helper, runtime, player, charges.getLast());
        int base = restricted ? sharpness.value().getMaxLevel() : 15;
        helper.assertTrue(charges.getLast().results().getFirst().code() == ResultCode.SUCCESS
                        && player.getMainHandItem().getEnchantments().getLevel(sharpness) == base
                        && ItemProperties.aura(player.getMainHandItem()).isPresent(),
                "A53 raw registry write ignored the enchantment grade or removed the held aura");

        if (restricted && CorpsePower.hasD4cPublication()) {
            var part = TwohCorpseLimits.part("left_arm");
            player.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(part)));
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            CorpsePower.refresh(player);
            helper.assertTrue(CorpsePower.partIds(player).contains(part), "A53 enchantment fixture did not publish the arm");
            arm(helper, runtime, player, target, overwrite, null);
            release(helper, runtime, player, charges.getLast());
            helper.assertTrue(charges.getLast().results().getFirst().code() == ResultCode.SUCCESS
                            && player.getMainHandItem().getEnchantments().getLevel(sharpness) == 10,
                    "A53 left arm did not raise the enchantment limit to ten");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_durability_runtime")
    public static void a53NeverConsumedWritesTheEffectiveChanceAndKeepsItAfterPartLoss(GameTestHelper helper) {
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwriteChargeV2Payload charge) {
                charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "A53 preservation fixture could not summon TWOH");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.ARROW));
        var runtime = new TwohOverwriteRuntime();
        TwohSoulEnergy.set(player, 1_000_000);
        var id = TheWorldOverHeavenAddon.id("item_never_consumed");
        var op = new Operation(OverwriteDefinitions.current().indexOf(id), TargetMode.HELD_MAIN,
                1, -1, -1, false, null, -1);
        var target = new TargetRef(TargetKind.HELD_MAIN, -1);
        arm(helper, runtime, player, target, op, null);
        release(helper, runtime, player, charges.getLast());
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
            arm(helper, runtime, player, target, op, null);
            release(helper, runtime, player, charges.getLast());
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

    private static void arm(GameTestHelper helper, TwohOverwriteRuntime runtime, TwohMockPlayer player,
            TargetRef target, Operation operation, ItemEdit edit) {
        helper.assertTrue(runtime.openPage(player), "A53 could not open the durability page");
        var state = TwohOverwriteRuntime.state(player);
        var nonce = state.session.open(player, state).nonce();
        TwohOverwriteRuntime.arm(player, new Arm(nonce, target, operation, -1, List.of(), edit));
        helper.assertTrue(runtime.startCharge(player), "A53 could not charge the locked item write. Operation="
                + operation + " pending=" + state.assignments.size());
    }

    private static void release(GameTestHelper helper, TwohOverwriteRuntime runtime, TwohMockPlayer player,
            OverwriteChargeV2Payload start) {
        var clock = helper.getLevel().getServer().getWorldData().overworldData();
        long tick = clock.getGameTime();
        try {
            clock.setGameTime(tick + start.requiredTicks());
            runtime.releaseCharge(player, true);
        } finally {
            clock.setGameTime(tick);
        }
    }
}
