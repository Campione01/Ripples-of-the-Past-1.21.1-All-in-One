package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleGameRuleIndex;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleRitualGameTests {
    private static final TargetRef HERE = new TargetRef(TargetKind.WORLD, -1);
    private static final Operation WORLD = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);

    private TwohWorldRuleRitualGameTests() {}

    /**
     * A Stand user with a page open, rich enough for any automatic game rule and, where D4C enforces the Saint's
     * Corpse, holding the whole of it a universe rule asks for; what he writes ends with the test.
     */
    private static final class Rig {
        final TwohMockPlayer owner;
        final List<OverwritePagePayload> pages = new ArrayList<>();
        final List<OverwriteChargeV2Payload> charges = new ArrayList<>();

        Rig(GameTestHelper helper, Runnable restore) {
            owner = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                    if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
                }
            });
            NetworkRegistry.configureMockConnection(owner.connection.getConnection());
            var server = helper.getLevel().getServer();
            helper.testInfo.addListener(new GameTestListener() {
                private void cleanup() {
                    zones().forEach(zone -> TwohWorldRules.remove(server, zone.id()));
                    restore.run();
                }
                @Override public void testStructureLoaded(GameTestInfo info) {}
                @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
                @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
                @Override public void testAddedForRerun(GameTestInfo previous, GameTestInfo next, GameTestRunner runner) {}
            });
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            power.setStand(type);
            helper.assertTrue(type.summon(owner, power), "Could not summon for the game rule");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                TwohMaterialAreaRuntimeGameTests.giveFullCorpse(owner);
            }
            TwohSoulEnergy.set(owner, 50_000_000L);
            helper.assertTrue(new TwohOverwriteRuntime().openPage(owner), "Could not open the page for the game rule");
        }

        int index(GameTestHelper helper, String gamerule) {
            int index = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList()
                    .indexOf(WorldRuleGameRuleIndex.id(gamerule));
            helper.assertTrue(index >= 0, "The automatic catalogue does not list " + gamerule);
            return index;
        }

        OverwriteClientPayloads.Arm inscription(WorldOrder order) {
            return new OverwriteClientPayloads.Arm(pages.getLast().nonce(), HERE, WORLD, -1, List.of(), null, order);
        }

        /** Write on the page; the charge that begins, null when the order is not taken. */
        @Nullable
        OverwriteChargeV2Payload write(OverwriteClientPayloads.Arm arm) {
            int sent = charges.size();
            TwohOverwriteWrites.arm(owner, arm);
            return charges.size() > sent && charges.getLast().phase() == ChargePhase.START ? charges.getLast() : null;
        }

        boolean written() {
            var end = charges.getLast();
            return end.phase() == ChargePhase.END && end.results().size() == 1
                    && end.results().getFirst().code() == ResultCode.SUCCESS;
        }

        List<rotp.addons.twoh.worldrules.WorldRuleZone> zones() {
            return TwohWorldRules.allZones(owner.server).stream().filter(zone -> zone.owner().equals(owner.getUUID()))
                    .toList();
        }
    }

    @GameTest(template = "empty", batch = "twoh_timed_inscription")
    public static void rejectTimedInscription(GameTestHelper helper) {
        var rig = new Rig(helper, () -> {});
        var arm = rig.inscription(new WorldOrder(rig.index(helper, "doMobLoot"), 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        helper.assertTrue(rig.write(arm.withHoldSeconds(1)) == null && rig.zones().isEmpty(), "An inscription accepted a duration");
        helper.assertTrue(rig.write(arm) != null, "The unmodified inscription was refused");
        TwohOverwriteRuntime.clear(rig.owner);
        helper.succeed();
    }

    /** The time a maintained rule is set to run counts from the moment it is written, and is the one it was set to then. */
    @GameTest(template = "empty", batch = "twoh_timed_ritual", timeoutTicks = 200)
    public static void aRulesPresetTimeRunsFromTheEndOfHisLine(GameTestHelper helper) {
        var rig = new Rig(helper, () -> {});
        var owner = rig.owner;
        var id = TheWorldOverHeavenAddon.id("no_teleport");
        int index = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList().indexOf(id);
        var order = new WorldOrder(index, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
        var arm = rig.inscription(order);
        long balance = TwohSoulEnergy.get(owner);
        long pressed = owner.level().getGameTime();
        var start = rig.write(arm.withHoldSeconds(2));
        helper.assertTrue(start != null, "The timed rule did not start his line");
        TwohOverwriteWrites.arm(owner, new OverwriteClientPayloads.Arm(arm.nonce(), HERE, WORLD, 2,
                List.of(), null, order).withHoldSeconds(4));
        helper.assertValueEqual(TwohOverwriteOrder.preset(owner, 2).holdSeconds(), 4, "World slot snapshot");
        TwohOverwriteSession.setHold(owner, new OverwriteClientPayloads.SetHold(arm.nonce(), new HoldKey(HoldDomain.RULE, id), 7));
        helper.runAfterDelay(start.requiredTicks() + 1, () -> {
            helper.assertTrue(rig.written() && rig.zones().size() == 1, "The timed rule was not written: " + rig.charges);
            var created = rig.zones().getFirst();
            helper.assertTrue(created.holdEndsAt() == pressed + start.requiredTicks() + 40
                            && TwohSoulEnergy.get(owner) == balance - start.cost(),
                    "His line, a new default or prepaid upkeep changed the time the rule was set to: " + created);
            helper.succeed();
        });
    }

    /**
     * US2-D03 (TW-WRX-1): beginning to write doMobLoot leaves the vanilla value alone. As his line ends the
     * whole-universe rule is written and paid, and ending it restores the original value.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike", timeoutTicks = 200)
    public static void us2d03DoMobLootChangesOnceWrittenAndEndsBack(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var rig = new Rig(helper, () -> mobLoot.set(original, server));
        var owner = rig.owner;
        int index = rig.index(helper, "doMobLoot");
        long before = TwohSoulEnergy.get(owner);
        var start = rig.write(rig.inscription(new WorldOrder(index, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0)));
        helper.assertTrue(start != null && mobLoot.get() && rig.zones().isEmpty() && TwohSoulEnergy.get(owner) == before,
                "Beginning to write doMobLoot must leave the rule and soul balance untouched");
        helper.runAfterDelay(start.requiredTicks() + 1, () -> {
            var zones = rig.zones();
            helper.assertTrue(rig.written() && !mobLoot.get() && zones.size() == 1, "The write must switch doMobLoot off");
            helper.assertTrue(start.cost() > 0 && TwohSoulEnergy.get(owner) == before - start.cost(),
                    "The write must debit exactly the opening price");
            helper.assertTrue(TwohWorldRules.remove(server, zones.getFirst().id()) && mobLoot.get(),
                    "Ending the rule did not give the vanilla doMobLoot value back");
            helper.succeed();
        });
    }

    /**
     * US2-D03 (TW-WRX-1): an integer game rule needs a value before it can be written. The write sets the game rule,
     * the page lists the zone and current value, and ending the rule restores the vanilla value.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike", timeoutTicks = 200)
    public static void us2d03IntegerGameRuleIsWrittenWithItsValueAndReadBack(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var cramming = server.getGameRules().getRule(GameRules.RULE_MAX_ENTITY_CRAMMING);
        int original = cramming.get();
        var rig = new Rig(helper, () -> cramming.set(original, server));
        var owner = rig.owner;
        int index = rig.index(helper, "maxEntityCramming");
        var definition = WorldRuleViews.definitions().get(index);
        helper.assertTrue(definition.inputKind() == InputKind.INTEGER && definition.integerBounds() != null
                        && definition.integerBounds().min() == 0 && definition.integerBounds().max() == 64
                        && "gamerule.category.mobs".equals(definition.groupKey())
                        && "gamerule.maxEntityCramming".equals(definition.nameKey()),
                "The server did not describe maxEntityCramming as a bounded integer of the mobs category: " + definition);
        helper.assertTrue(rig.write(rig.inscription(new WorldOrder(index, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0))) == null,
                "An integer rule without its value was taken");
        var start = rig.write(rig.inscription(new WorldOrder(index, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, 10)));
        helper.assertTrue(start != null && cramming.get() == original,
                "Beginning to write an integer rule with its value must leave the world untouched");
        helper.runAfterDelay(start.requiredTicks() + 1, () -> {
            var zones = rig.zones();
            helper.assertTrue(rig.written() && cramming.get() == 10 && zones.size() == 1,
                    "The write did not set maxEntityCramming to 10: " + cramming.get());
            var page = WorldRuleViews.worldPage(owner);
            var listed = page.zones().stream().filter(zone -> zone.ruleIndex() == index).toList();
            helper.assertTrue(listed.size() == 1 && Integer.valueOf(10).equals(listed.getFirst().integerValue())
                            && listed.getFirst().optionIndex() == -1,
                    "The page does not list the integer zone with its value: " + listed);
            var present = page.rules().stream().filter(rule -> rule.ruleIndex() == index).toList();
            helper.assertTrue(!present.isEmpty() && present.stream().allMatch(rule -> Integer.valueOf(10)
                            .equals(rule.currentValue())),
                    "The page does not tell the rule's present value: " + present);
            helper.assertTrue(TwohWorldRules.remove(server, zones.getFirst().id()) && cramming.get() == original,
                    "Ending the rule did not give the vanilla maxEntityCramming value back");
            helper.succeed();
        });
    }
}
