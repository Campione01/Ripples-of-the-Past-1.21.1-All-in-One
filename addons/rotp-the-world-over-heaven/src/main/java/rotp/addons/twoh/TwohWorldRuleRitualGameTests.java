package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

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
        final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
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
            helper.assertTrue(type.summon(owner, power), "Could not summon for the game rule strike");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                TwohMaterialAreaRuntimeGameTests.giveFullCorpse(owner);
            }
            TwohSoulEnergy.set(owner, 50_000_000L);
            helper.assertTrue(runtime.openPage(owner), "Could not open the page for the game rule strike");
        }

        int index(GameTestHelper helper, String gamerule) {
            int index = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList()
                    .indexOf(WorldRuleGameRuleIndex.id(gamerule));
            helper.assertTrue(index >= 0, "The automatic catalogue does not list " + gamerule);
            return index;
        }

        void arm(WorldOrder order) {
            TwohOverwriteRuntime.arm(owner, new OverwriteClientPayloads.Arm(pages.getLast().nonce(), HERE, WORLD, -1,
                    List.of(), null, order));
        }

        TwohOverwriteOrder pinned() {
            return TwohOverwriteRuntime.state(owner).pinnedWorld;
        }

        void strike(GameTestHelper helper) {
            int sent = charges.size();
            runtime.strike(owner);
            helper.assertTrue(charges.size() == sent + 1, "One world rule strike must send one result packet");
            var result = charges.getLast();
            helper.assertTrue(result.phase() == ChargePhase.END && result.requiredTicks() == 0
                            && result.results().size() == 1 && result.results().getFirst().code() == ResultCode.SUCCESS,
                    "The world rule did not write immediately: " + result);
        }

        List<rotp.addons.twoh.worldrules.WorldRuleZone> zones() {
            return TwohWorldRules.allZones(owner.server).stream().filter(zone -> zone.owner().equals(owner.getUUID()))
                    .toList();
        }
    }

    /** Owner decision 10: a tap of X with a world rule chosen leaves the world, the souls and the choice alone. */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike")
    public static void d10ATapNeverCastsTheChosenWorldRule(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var rig = new Rig(helper, () -> mobLoot.set(original, server));
        var owner = rig.owner;
        rig.arm(new WorldOrder(rig.index(helper, "doMobLoot"), 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        long before = TwohSoulEnergy.get(owner);
        helper.assertTrue(rig.pinned() != null && rig.runtime.writeWithoutContact(owner),
                "A tap with a world rule chosen must be taken without a contact write");
        helper.assertTrue(mobLoot.get() && rig.zones().isEmpty() && rig.pinned() != null
                        && TwohSoulEnergy.get(owner) == before,
                "A tap must not cast the world rule nor use up the choice");
        helper.succeed();
    }

    /** Owner decision 10: holding casts the chosen rule; a release before the hold is full casts nothing. */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike", timeoutTicks = 1200)
    public static void d10HoldingCastsTheChosenWorldRule(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var rig = new Rig(helper, () -> mobLoot.set(original, server));
        var owner = rig.owner;
        rig.arm(new WorldOrder(rig.index(helper, "doMobLoot"), 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        long before = TwohSoulEnergy.get(owner);
        helper.assertTrue(rig.runtime.startWorldHold(owner), "The hold did not start on the chosen world rule");
        var start = rig.charges.getLast();
        helper.assertTrue(start.phase() == ChargePhase.START && !start.batch()
                        && start.requiredTicks() >= TwohOverwriteRuntime.WORLD_HOLD_MIN_TICKS,
                "The hold must tell the client its length as a single charge: " + start);
        helper.assertTrue(!rig.runtime.releaseCharge(owner, true) && mobLoot.get() && rig.pinned() != null
                        && TwohSoulEnergy.get(owner) == before,
                "Letting go early must cast nothing and keep the choice");
        helper.assertTrue(rig.runtime.startWorldHold(owner), "The hold did not start again");
        int required = rig.charges.getLast().requiredTicks();
        helper.runAfterDelay(required + 1, () -> {
            helper.assertTrue(rig.runtime.releaseCharge(owner, true), "A full hold did not cast the world rule");
            helper.assertTrue(!mobLoot.get() && rig.zones().size() == 1 && rig.pinned() == null
                            && TwohSoulEnergy.get(owner) < before,
                    "The full hold must switch doMobLoot off, pay and use up the choice");
            helper.succeed();
        });
    }

    /**
     * US2-D03 (TW-WRX-1): selecting doMobLoot leaves the vanilla value alone. The strike writes and pays
     * for the whole-universe rule at once, and ending it restores the original value.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike")
    public static void us2d03DoMobLootChangesOnStrikeAndEndsBack(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var rig = new Rig(helper, () -> mobLoot.set(original, server));
        var owner = rig.owner;
        int index = rig.index(helper, "doMobLoot");
        long before = TwohSoulEnergy.get(owner);
        rig.arm(new WorldOrder(index, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        helper.assertTrue(rig.pinned() != null && mobLoot.get() && rig.zones().isEmpty()
                        && TwohSoulEnergy.get(owner) == before,
                "Pinning the doMobLoot order must leave the rule and soul balance untouched");
        long price = rig.pinned().worldRule().preview(owner).openingSouls();
        rig.strike(helper);
        var zones = rig.zones();
        helper.assertTrue(!mobLoot.get() && zones.size() == 1 && rig.pinned() == null,
                "The strike must switch doMobLoot off and consume the pin");
        helper.assertTrue(price > 0 && TwohSoulEnergy.get(owner) == before - price,
                "The strike must debit exactly the opening price");
        helper.assertTrue(TwohWorldRules.remove(server, zones.getFirst().id()) && mobLoot.get(),
                "Ending the rule did not give the vanilla doMobLoot value back");
        helper.succeed();
    }

    /**
     * US2-D03 (TW-WRX-1): an integer game rule needs a value before it can be pinned. The strike sets the game rule,
     * the page lists the zone and current value, and ending the rule restores the vanilla value.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_strike")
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
        rig.arm(new WorldOrder(index, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        helper.assertTrue(rig.pinned() == null, "An integer rule without its value was pinned");
        rig.arm(new WorldOrder(index, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, 10));
        helper.assertTrue(rig.pinned() != null && cramming.get() == original,
                "Pinning an integer rule with its value must leave the world untouched");
        rig.strike(helper);
        var zones = rig.zones();
        helper.assertTrue(cramming.get() == 10 && zones.size() == 1,
                "The strike did not set maxEntityCramming to 10: " + cramming.get());
        var page = WorldRuleViews.worldPage(owner, null);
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
    }
}
