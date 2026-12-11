package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleOrderGameTests {
    private static final TargetRef HERE = new TargetRef(TargetKind.WORLD, -1);
    private static final Operation WORLD = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);

    private TwohWorldRuleOrderGameTests() {}

    @GameTest(template = "empty", batch = "twoh_world_rule_order")
    public static void typedWorldRulePresetsPreserveInputsAndRecheckTheCatalog(GameTestHelper helper) {
        var integerDefinition = integerRule(new IntegerBounds(-8, 8));
        var booleanRule = new WorldRuleDefinition(TheWorldOverHeavenAddon.id("fixture_boolean"), "misc",
                List.of("false", "true"), List.of(RuleScope.UNIVERSE), List.of(RuleForm.INSCRIBED), 1,
                "gamerule.fixtureBoolean", "gamerule.fixtureBoolean.description", "gamerule.category.misc",
                null, null, "fixtureBoolean", InputKind.BOOLEAN, null, 0);
        var definitions = List.of(integerDefinition, booleanRule);
        var minimum = new WorldOrder(0, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, Integer.MIN_VALUE);
        var maximum = new WorldOrder(0, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, Integer.MAX_VALUE);
        var falseSelection = new WorldOrder(1, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0);
        for (var selection : List.of(minimum, maximum, falseSelection)) {
            var order = TwohWorldRuleOrder.fromWire(definitions, selection);
            helper.assertTrue(order != null, "A valid typed world order was rejected");
            var expected = selection.integerValue() == null ? "false" : selection.integerValue().toString();
            helper.assertValueEqual(order.save().getString("option"), expected, "Presets must store the exact request");
            var loaded = TwohWorldRuleOrder.load(order.save());
            helper.assertValueEqual(loaded, order, "The typed preset failed its NBT round trip");
            helper.assertValueEqual(loaded.wire(definitions), selection, "The restored preset changed its selection");
        }

        var order = TwohWorldRuleOrder.fromWire(definitions, minimum);
        helper.assertTrue(order.wire(List.of()) == null, "A preset survived removal of its rule");
        helper.assertTrue(order.wire(List.of(integerRule(null))) == null, "A preset survived removal of its bounds");
        helper.assertValueEqual(order.wire(List.of(integerRule(new IntegerBounds(0, 1)))), minimum,
                "The new definition must receive the original request for clamping");
        var replacement = new WorldRuleDefinition(integerDefinition.id(), "misc",
                List.of(Integer.toString(Integer.MIN_VALUE)), List.of(RuleScope.UNIVERSE), List.of(RuleForm.INSCRIBED), 1);
        helper.assertTrue(order.wire(List.of(replacement)) == null, "A preset was reinterpreted as a different input type");
        var overflow = order.save();
        overflow.putString("option", "2147483648");
        helper.assertTrue(TwohWorldRuleOrder.load(overflow) == null, "A saved integer exceeded the signed range");

        helper.assertTrue(TwohWorldRuleOrder.fromWire(definitions,
                new WorldOrder(0, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0)) == null,
                "An integer rule accepted a missing value");
        helper.assertTrue(TwohWorldRuleOrder.fromWire(definitions,
                new WorldOrder(1, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, 0)) == null,
                "A Boolean rule accepted an integer field");
        helper.assertTrue(TwohWorldRuleOrder.fromWire(definitions,
                new WorldOrder(1, 2, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0)) == null,
                "A Boolean rule accepted an unknown option");
        helper.assertTrue(TwohWorldRuleOrder.fromWire(definitions,
                new WorldOrder(0, -1, RuleScope.DIMENSION, RuleForm.INSCRIBED, 0, 1)) == null,
                "A server-wide rule accepted a dimension scope");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_world_rule_order")
    public static void legacyWorldRulePresetsKeepFixedAndChoiceOptions(GameTestHelper helper) {
        var id = TheWorldOverHeavenAddon.id("fixture_legacy");
        var scopes = List.of(RuleScope.DIMENSION);
        var forms = List.of(RuleForm.INSCRIBED);
        var legacy = new CompoundTag();
        legacy.putString("rule", id.toString());
        legacy.putString("option", "");
        legacy.putString("scope", RuleScope.DIMENSION.name());
        legacy.putString("form", RuleForm.INSCRIBED.name());
        legacy.putInt("radius", 0);
        var fixedRule = new WorldRuleDefinition(id, "fixture", List.of(), scopes, forms, 1);
        var fixed = TwohWorldRuleOrder.load(legacy);
        helper.assertValueEqual(fixed.wire(List.of(fixedRule)),
                new WorldOrder(0, -1, RuleScope.DIMENSION, RuleForm.INSCRIBED, 0),
                "A legacy fixed preset lost its empty option");
        helper.assertValueEqual(fixed.save(), legacy, "Saving a legacy fixed preset changed its NBT structure");
        helper.assertTrue(TwohWorldRuleOrder.fromWire(List.of(fixedRule),
                new WorldOrder(0, -1, RuleScope.DIMENSION, RuleForm.INSCRIBED, 0, 0)) == null,
                "A fixed rule accepted a surplus value");

        legacy.putString("option", "thunder");
        var choiceRule = new WorldRuleDefinition(id, "fixture", List.of("clear", "thunder"), scopes, forms, 1);
        var choice = TwohWorldRuleOrder.load(legacy);
        helper.assertValueEqual(choice.wire(List.of(choiceRule)),
                new WorldOrder(0, 1, RuleScope.DIMENSION, RuleForm.INSCRIBED, 0),
                "A legacy choice preset must resolve by its stored option name");
        helper.assertValueEqual(choice.save(), legacy, "Saving a legacy choice preset changed its NBT structure");
        helper.succeed();
    }

    private static WorldRuleDefinition integerRule(@Nullable IntegerBounds bounds) {
        return new WorldRuleDefinition(TheWorldOverHeavenAddon.id("fixture_integer"), "misc", List.of(),
                List.of(RuleScope.UNIVERSE), List.of(RuleForm.INSCRIBED), 1,
                "gamerule.fixtureInteger", "gamerule.fixtureInteger.description", "gamerule.category.misc",
                "minecraft", "Minecraft", "fixtureInteger", InputKind.INTEGER, bounds, 1);
    }

    @GameTest(template = "empty", batch = "twoh_world_rule_order", timeoutTicks = 450)
    public static void worldRulePresetChargesOnlyAfterItsRitualAndOnlyOnce(GameTestHelper helper) {
        var pages = new ArrayList<OverwritePagePayload>();
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon for the world rule preset");
        TwohSoulEnergy.set(owner, 5_000);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(owner), "Could not capture the rule catalogue");
        var id = TheWorldOverHeavenAddon.id("no_teleport");
        int index = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList().indexOf(id);
        var selected = new WorldOrder(index, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
        var forged = new OverwriteClientPayloads.Arm(SessionNonce.from(UUID.randomUUID()), HERE, WORLD, 5,
                List.of(), null, selected);
        TwohOverwriteRuntime.arm(owner, forged);
        helper.assertTrue(TwohOverwriteOrder.preset(owner, 5).worldRule() == null,
                "A world-rule preset accepted a mismatched page nonce");
        var valid = new OverwriteClientPayloads.Arm(pages.getLast().nonce(), HERE, WORLD, 5,
                List.of(), null, selected);
        TwohOverwriteRuntime.arm(owner, valid);
        helper.assertTrue(TwohOverwriteOrder.presets(owner).stream().anyMatch(p -> p.slot() == 5 && selected.equals(p.worldRule())),
                "The preset did not retain the selected world rule");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 5_000L, "Saving a rule preset did not charge");
        TwohOverwriteRuntime.pick(owner, new OverwriteClientPayloads.PresetPick(5));
        var quote = TwohOverwriteOrder.armed(owner).worldRule().preview(owner);
        helper.assertTrue(quote.ritualTicks() > 0 && quote.openingSouls() > 0,
                "The fixture needs a rule with a ritual and opening cost");
        helper.assertTrue(runtime.startCharge(owner), "The world rule preset did not start its ritual");
        var progress = charges.getLast();
        helper.assertValueEqual(progress.requiredTicks(), quote.ritualTicks(), "The charge uses the rule's actual ritual length");
        runtime.releaseCharge(owner, true);
        helper.assertTrue(TwohWorldRules.ownedCount(owner.server, owner.getUUID()) == 0 && TwohSoulEnergy.get(owner) == 5_000,
                "Release before the ritual ended created a zone or spent souls");
        helper.assertTrue(runtime.startCharge(owner), "The canceled ritual did not restart");
        helper.runAfterDelay(quote.ritualTicks() + 1, () -> {
            runtime.releaseCharge(owner, true);
            var created = TwohWorldRules.zones(helper.getLevel()).stream()
                    .filter(zone -> zone.owner().equals(owner.getUUID()) && zone.rule().equals(id)).toList();
            try {
                helper.assertValueEqual(created.size(), 1, "The released world rule created one zone");
                helper.assertValueEqual(TwohSoulEnergy.get(owner), 5_000L - quote.openingSouls(),
                        "The world rule did not debit exactly the quoted opening cost");
                runtime.releaseCharge(owner, true);
                helper.assertValueEqual(TwohSoulEnergy.get(owner), 5_000L - quote.openingSouls(),
                        "A second release billed the rule again");
            } finally {
                created.forEach(zone -> TwohWorldRules.remove(owner.server, zone.id()));
            }
            helper.succeed();
        });
    }


    @GameTest(template = "empty", batch = "twoh_overwrite_quotes")
    public static void formQuoteWireRoundTripsChoiceAndRefusal(GameTestHelper helper) {
        var target = new TargetRef(TargetKind.CROSSHAIR, -1);
        var entity = new OverwriteQuotes.Selection(target, new Operation(3, TargetMode.CROSSHAIR,
                0, -1, -1, false, new ResultRef(FormKind.ENTITY, 11), -1));
        var block = new OverwriteQuotes.Selection(target, new Operation(3, TargetMode.CROSSHAIR,
                0, -1, -1, false, new ResultRef(FormKind.BLOCK, 13), -1));
        var nonce = SessionNonce.from(UUID.randomUUID());
        var request = new OverwriteQuotes.Request(nonce, 17, List.of(entity, block));
        var response = new OverwriteQuotes.Reply(nonce, 17, List.of(
                new OverwriteQuotes.Quote(entity, Code.OK, 560),
                new OverwriteQuotes.Quote(block, Code.SPECIAL, -1)));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OverwriteQuotes.Request.STREAM_CODEC.encode(buffer, request);
            OverwriteQuotes.Reply.STREAM_CODEC.encode(buffer, response);
            helper.assertValueEqual(OverwriteQuotes.Request.STREAM_CODEC.decode(buffer), request,
                    "The price request must preserve each registry choice and its order");
            helper.assertValueEqual(OverwriteQuotes.Reply.STREAM_CODEC.decode(buffer), response,
                    "The price response must preserve the amount and refusal for the corresponding choice");
            helper.assertFalse(buffer.isReadable(), "The quote wire left unread bytes");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_quotes")
    public static void operationQuoteSharesLiveCostWithoutArmingOrSpending(GameTestHelper helper) {
        var pages = new ArrayList<OverwritePagePayload>();
        var replies = new ArrayList<OverwriteQuotes.Reply>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                if (custom.payload() instanceof OverwriteQuotes.Reply reply) replies.add(reply);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon for quote fixture");
        owner.setHealth(10);
        TwohSoulEnergy.set(owner, 1_000);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(owner), "Quote fixture needs a page");
        var nonce = pages.getLast().nonce();
        var heal = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("heal")),
                TargetMode.SELF, 5, -1, 0, false, null, -1);
        var request = new OverwriteQuotes.Selection(new TargetRef(TargetKind.SELF, -1), heal);
        TwohOverwriteRuntime.quoteOperations(owner, new OverwriteQuotes.Request(
                SessionNonce.from(UUID.randomUUID()), 12, List.of(request)));
        helper.assertTrue(replies.isEmpty(), "Quoting accepted a stale page nonce");
        TwohOverwriteRuntime.quoteOperations(owner, new OverwriteQuotes.Request(nonce, 13, List.of(request)));
        var order = TwohOverwriteOrder.fromWire(owner, heal, null, List.of(), null);
        var check = TwohOverwriteRuntime.check(owner, new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false), order);
        var quote = replies.getLast();
        helper.assertTrue(check.code() == Code.OK && check.cost() > 0 && quote.nonce().equals(nonce)
                        && quote.requestId() == 13 && quote.quotes().equals(List.of(new OverwriteQuotes.Quote(request, Code.OK, check.cost()))),
                "Quote did not reflect the live server cost and selection");
        helper.assertTrue(TwohOverwriteRuntime.state(owner).assignments.isEmpty()
                        && TwohSoulEnergy.get(owner) == 1_000 && owner.getHealth() == 10,
                "Price preview must not arm, spend, or write");
        helper.succeed();
    }


    @GameTest(template = "empty", batch = "twoh_overwrite_presets")
    public static void unpinHidesDefaultSlotAfterReopeningAndAllowsRepin(GameTestHelper helper) {
        var pages = new ArrayList<OverwritePagePayload>();
        var updates = new ArrayList<rotp.addons.twoh.net.OverwritePageUpdatePayload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                if (custom.payload() instanceof rotp.addons.twoh.net.OverwritePageUpdatePayload update) updates.add(update);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon for the preset test");
        TwohSoulEnergy.set(owner, 2_000L);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(owner), "Could not open the preset page");
        int slot = 0;
        var page = pages.getLast();
        var preset = page.presets().stream().filter(entry -> entry.slot() == slot).findFirst().orElseThrow();
        var unpin = new Operation(-1, TargetMode.CROSSHAIR, 0, 0, -1, false, null, -1);
        TwohOverwriteRuntime.arm(owner, new OverwriteClientPayloads.Arm(
                SessionNonce.from(UUID.randomUUID()), TargetRef.NONE, unpin, slot));
        helper.assertTrue(TwohOverwriteOrder.preset(owner, slot) != null, "A stale nonce cleared the preset");
        TwohOverwriteRuntime.arm(owner, new OverwriteClientPayloads.Arm(page.nonce(), TargetRef.NONE, unpin, slot));
        helper.assertTrue(TwohOverwriteOrder.preset(owner, slot) == null && !updates.isEmpty()
                        && updates.getLast().presets().stream().noneMatch(entry -> entry.slot() == slot),
                "Clearing the slot must replace its default with a stored empty slot and sync it");
        helper.assertTrue(runtime.openPage(owner) && pages.getLast().presets().stream().noneMatch(entry -> entry.slot() == slot),
                "Reopening the page restored a cleared preset");
        TwohOverwriteRuntime.arm(owner, new OverwriteClientPayloads.Arm(
                pages.getLast().nonce(), TargetRef.NONE, preset.operation(), slot));
        helper.assertTrue(TwohOverwriteOrder.preset(owner, slot) != null
                        && updates.getLast().presets().stream().anyMatch(entry -> entry.slot() == slot),
                "Saving again must replace the empty slot and sync it");
        helper.assertValueEqual(TwohSoulEnergy.get(owner), 2_000L, "Editing preset slots does not spend souls");
        helper.succeed();
    }


    @GameTest(template = "empty", batch = "twoh_world_rule_restore", timeoutTicks = 240)
    public static void restoreWorldRuleUsesThePageBlockAndTheOwnersRecordedPrice(GameTestHelper helper) {
        var pages = new ArrayList<OverwritePagePayload>();
        var charges = new ArrayList<OverwriteChargeV2Payload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        var level = helper.getLevel();
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(type);
        helper.assertTrue(type.summon(owner, power), "Could not summon for zone restoration");
        if (TwohCorpseLimits.restrictionsEnabled()) {
            var ears = TwohCorpseLimits.part("ears");
            var part = BuiltInRegistries.ITEM.get(ears);
            helper.assertTrue(part != Items.AIR, "The installed D4C has no ears item");
            owner.getInventory().setItem(0, part.getDefaultInstance());
            @SuppressWarnings("unchecked")
            var held = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                    ResourceLocation.parse("rotp_d4c:held_saint_corpse"));
            if (held != null) owner.setData(held, Set.of(ears));
            CorpsePower.refresh(owner);
            helper.assertTrue(CorpsePower.partIds(owner).contains(ears),
                    "The inscription fixture needs the published ears part");
        }
        var stand = power.getSummonedStandEntity();
        stand.setManuallyControlled(true);
        stand.setNoGravity(true);
        BlockPos target = helper.absolutePos(BlockPos.ZERO).offset(2, 3, 0);
        Vec3 eye = Vec3.atCenterOf(target).add(-1.5, 0, 0);
        Vec3 close = eye.subtract(0, stand.getEyeHeight(), 0);
        stand.setPos(close);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
        stand.setXRot(0);
        var prior = level.getBlockState(target);
        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        var request = new TwohWorldRules.Request(TheWorldOverHeavenAddon.id("no_teleport"), "", Scope.AREA, Form.INSCRIBED, 16);
        TwohSoulEnergy.set(owner, 25_000);
        var cast = TwohWorldRules.cast(owner, request);
        helper.assertTrue(cast.success() && cast.zone() != null, "Could not create the inscription to restore: " + cast);
        var zone = cast.zone();
        helper.testInfo.addListener(new GameTestListener() {
            private void cleanup() {
                TwohWorldRules.remove(owner.server, zone.id());
                level.setBlockAndUpdate(target, prior);
            }
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
            @Override public void testAddedForRerun(GameTestInfo previous, GameTestInfo next, GameTestRunner runner) {}
        });
        long before = TwohSoulEnergy.get(owner);
        long cost = TwohWorldRules.quoteRestore(owner, zone.id(), target).openingSouls();
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(owner), "Could not capture the block for restoration");
        var page = pages.getLast();
        int row = page.world().zones().stream().map(WorldZone::id).toList().indexOf(zone.id());
        helper.assertTrue(row >= 0 && cost > 0 && page.world().restores().stream()
                        .anyMatch(item -> item.zoneId() == zone.id() && item.price() == cost),
                "The page did not list the exact restoration price");
        var operation = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("restore_truth")),
                TargetMode.WORLD, 0, -1, -1, false, null, row);
        var arm = new OverwriteClientPayloads.Arm(page.nonce(), HERE, operation, -1);
        stand.setPos(close.add(0, 10, 0));
        TwohOverwriteRuntime.arm(owner, arm);
        helper.assertTrue(TwohOverwriteRuntime.state(owner).assignments.isEmpty(),
                "Restoration armed after its block moved outside the Stand's reach");
        stand.setPos(close);
        TwohOverwriteRuntime.arm(owner, arm);
        helper.assertTrue(runtime.startCharge(owner), "The owner could not start a reachable restoration");
        helper.runAfterDelay(charges.getLast().requiredTicks() + 1, () -> {
            stand.setPos(close);
            runtime.releaseCharge(owner, true);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), before - cost, "Restoration exact 25% debit");
            helper.assertTrue(TwohWorldRules.zones(level).stream().noneMatch(entry -> entry.id() == zone.id()),
                    "The selected inscription survived its restoration");
            helper.succeed();
        });
    }
}
