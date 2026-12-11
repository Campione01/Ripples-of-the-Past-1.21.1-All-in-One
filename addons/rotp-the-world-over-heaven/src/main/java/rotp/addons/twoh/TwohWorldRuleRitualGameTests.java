package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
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
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleGameRuleIndex;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldRuleRitualGameTests {
    private static final TargetRef HERE = new TargetRef(TargetKind.WORLD, -1);
    private static final Operation WORLD = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);
    /** The hold the S2 pass measured: 221 game ticks, short of a priced whole-universe rule's ritual. */
    private static final int SHORT_HOLD = 221;

    private TwohWorldRuleRitualGameTests() {}

    /** A Stand user with a page open, rich enough for any automatic game rule; what he writes ends with the test. */
    private static final class Rig {
        final TwohMockPlayer owner;
        final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        final List<OverwritePagePayload> pages = new ArrayList<>();
        final List<OverwriteChargeV2Payload> charges = new ArrayList<>();
        final List<Long> made = new ArrayList<>();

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
                    made.forEach(id -> TwohWorldRules.remove(server, id));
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
            helper.assertTrue(type.summon(owner, power), "Could not summon for the game rule ritual");
            TwohSoulEnergy.set(owner, 50_000_000L);
            helper.assertTrue(runtime.openPage(owner), "Could not open the page for the game rule ritual");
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

        int waiting() {
            return TwohOverwriteRuntime.state(owner).assignments.size();
        }

        List<rotp.addons.twoh.worldrules.WorldRuleZone> zones() {
            return TwohWorldRules.allZones(owner.server).stream().filter(zone -> zone.owner().equals(owner.getUUID()))
                    .toList();
        }
    }

    /**
     * US2-D03 (TW-WRX-1): doMobLoot written for the whole universe costs millions of souls, so its ritual is the
     * world-rule cap; a hold shorter than the ritual cancels and leaves the vanilla value alone, a hold that reaches it
     * turns the game rule off, and ending the rule gives the original value back.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_ritual", timeoutTicks = 1100)
    public static void us2d03DoMobLootChangesOnlyAfterTheWholeRitualAndEndsBack(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var rig = new Rig(helper, () -> mobLoot.set(original, server));
        var owner = rig.owner;
        int index = rig.index(helper, "doMobLoot");
        rig.arm(new WorldOrder(index, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        helper.assertTrue(rig.waiting() == 1, "The doMobLoot order was not queued as a waiting write");
        helper.assertTrue(rig.runtime.startCharge(owner), "The doMobLoot ritual did not start");
        int required = rig.charges.getLast().requiredTicks();
        LogUtils.getLogger().info("US2-D03 doMobLoot ritual: {} ticks required, short hold {} ticks", required, SHORT_HOLD);
        helper.assertTrue(required > SHORT_HOLD,
                "The ritual is " + required + " ticks; the measured hold of " + SHORT_HOLD + " would already do");
        long before = TwohSoulEnergy.get(owner);
        helper.runAfterDelay(SHORT_HOLD, () -> {
            boolean fired = rig.runtime.releaseCharge(owner, true);
            helper.assertTrue(!fired && mobLoot.get() && rig.zones().isEmpty() && TwohSoulEnergy.get(owner) == before,
                    "A " + SHORT_HOLD + "-tick hold of a " + required + "-tick ritual changed the world: fired=" + fired
                            + ", doMobLoot=" + mobLoot.get());
            helper.assertTrue(rig.waiting() == 1, "The cancelled hold dropped the waiting write");
            helper.assertTrue(rig.runtime.startCharge(owner), "The ritual did not restart after the cancelled hold");
            helper.runAfterDelay(required + 1, () -> {
                boolean done = rig.runtime.releaseCharge(owner, true);
                var zones = rig.zones();
                zones.forEach(zone -> rig.made.add(zone.id()));
                helper.assertTrue(done && !mobLoot.get() && zones.size() == 1,
                        "Holding the whole " + required + "-tick ritual did not switch doMobLoot off: released=" + done
                                + ", doMobLoot=" + mobLoot.get() + ", zones=" + zones.size());
                helper.assertTrue(TwohSoulEnergy.get(owner) < before, "The written rule did not charge the opening price");
                helper.assertTrue(TwohWorldRules.remove(server, zones.getFirst().id()) && mobLoot.get(),
                        "Ending the rule did not give the vanilla doMobLoot value back");
                helper.succeed();
            });
        });
    }

    /**
     * US2-D03 (TW-WRX-1): an integer game rule is written with its value. An order that names no value is refused (what the
     * page's World tab sent, so its write never became pending); with the value the whole ritual sets the game rule, the
     * page lists the zone with that value and the rule's present value, and ending the rule restores the vanilla value.
     */
    @GameTest(template = "empty", batch = "twoh_world_rule_ritual", timeoutTicks = 600)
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
        helper.assertTrue(rig.waiting() == 0, "An integer rule without its value was queued");
        rig.arm(new WorldOrder(index, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, 10));
        helper.assertTrue(rig.waiting() == 1, "An integer rule with its value was not queued");
        helper.assertTrue(rig.runtime.startCharge(owner), "The integer rule's ritual did not start");
        int required = rig.charges.getLast().requiredTicks();
        helper.runAfterDelay(required + 1, () -> {
            boolean done = rig.runtime.releaseCharge(owner, true);
            var zones = rig.zones();
            zones.forEach(zone -> rig.made.add(zone.id()));
            helper.assertTrue(done && cramming.get() == 10 && zones.size() == 1,
                    "Holding the whole " + required + "-tick ritual did not set maxEntityCramming to 10: released=" + done
                            + ", value=" + cramming.get() + ", zones=" + zones.size());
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
        });
    }
}
