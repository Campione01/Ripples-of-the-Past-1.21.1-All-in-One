package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.WorldModel.Form;
import rotp.addons.twoh.client.overwrite.WorldModel.Scope;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwHoldGameTests {
    private OwHoldGameTests() {}

    @GameTest(template = "empty", batch = "twoh_client_holds")
    public static void holdChoicesStayWithTheOrder(GameTestHelper helper) {
        var id = ResourceLocation.fromNamespaceAndPath("test", "hold");
        var def = new WorldModel.RuleDef(0, id, "combat", List.of("one", "two"),
                List.of(Scope.RADIUS, Scope.REALM), List.of(Form.HELD, Form.INSCRIBED), 0);
        WorldModel.acceptDefs(List.of(def));
        OwPrefs.owner("test|first");
        try {
            var rule = new HoldKey(HoldDomain.RULE, id);
            var op = new HoldKey(HoldDomain.OPERATION, id);
            OwPrefs.acceptHolds(Map.of(rule, 7, op, 11));
            var initial = WorldChoices.first(def, true);
            var changed = initial.withHoldSeconds(23);
            helper.assertTrue(!initial.equals(changed), "Two holds on the same rule collapsed to one order");
            helper.assertTrue(initial.holdSeconds() == 7 && OwPrefs.holdSeconds(op) == 11,
                    "Rule and operation preferences must be independent even for the same id");
            var edited = changed.withOption(1).withInteger(17).withScope(Scope.RADIUS, 64).withForm(Form.HELD);
            helper.assertTrue(edited.holdSeconds() == 23 && edited.integerValue() == 17 && edited.radius() == 64,
                    "Changing the option, number or scope lost the selected duration");
            var written = edited.withForm(Form.INSCRIBED);
            helper.assertTrue(written.withHoldSeconds(99).holdSeconds() == 0, "An inscription kept a hold");
            OwPrefs.acceptHolds(Map.of(rule, 31));
            helper.assertTrue(edited.holdSeconds() == 23 && written.withForm(Form.HELD).holdSeconds() == 31
                    && OwPrefs.holdSeconds(op) == 0, "Returning to held form must read the new full table");
            var slot = new OwModel.Preset(0, -1, 0, -1, initial, null, null, 37);
            helper.assertTrue(slot.world().holdSeconds() == 37, "The slot lost its own duration");
            OwPrefs.owner("test|second");
            helper.assertTrue(OwPrefs.holdSeconds(rule) == 0, "Another player inherited a hold");
            OwPrefs.acceptHolds(Map.of(rule, 3));
            OwPrefs.acceptHolds(Map.of());
            helper.assertTrue(OwPrefs.holdSeconds(rule) == 0, "An empty snapshot retained a hold");
        } finally {
            OwPrefs.owner("");
            WorldModel.reset();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_client_holds")
    public static void runningHoldsFollowTheServer(GameTestHelper helper) {
        var foreign = new WorldModel.Zone(0, 1, 0, 0, Scope.REALM, null, 0, "Same", Form.HELD);
        helper.assertTrue(!WorldModel.own(foreign, "Same"), "A matching display name granted zone ownership");
        var own = new WorldModel.Zone(1, 2, 0, 0, Scope.REALM, null, 0, "Old", Form.HELD, null, 205, true);
        var written = new WorldModel.Zone(2, 3, 0, 0, Scope.REALM, null, 0, "Old", Form.INSCRIBED, null, 0, true);
        var fist = new OwModel.ProcessEntry(57, Component.empty(), 3, 8, TheWorldOverHeavenAddon.id("fist_erase"),
                25, 180);
        var shield = new OwModel.ProcessEntry(58, Component.empty(), 1, 0,
                TheWorldOverHeavenAddon.id("negate_attacks"), Integer.MAX_VALUE * 20L, 180);
        var untimed = new OwModel.ProcessEntry(59, Component.empty(), 7, 1);
        helper.assertTrue(WorldModel.own(own, "New") && own.ticksLeft(200) == 5 && own.ticksLeft(206) == 0
                && written.ticksLeft(200) == -1, "A held zone lost its owner or its time, or a written one got a time");
        helper.assertTrue(fist.ticksLeft(170) == 25 && fist.ticksLeft(200) == 5 && fist.ticksLeft(206) == 0
                && fist.seconds() == 8 && untimed.ticksLeft(200) == -1
                && shield.ticksLeft(200) == Integer.MAX_VALUE * 20L - 20,
                "A countdown changed the elapsed seconds or lost precision");
        helper.succeed();
    }
}
