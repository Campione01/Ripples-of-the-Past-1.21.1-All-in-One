package rotp.addons.twoh;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFormAttributeGameTests {
    private static final long SOULS = 20_000;
    private static final TwohOverwriteRuntime.Bound SELF = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);

    private TwohFormAttributeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_form_attributes")
    public static void whatAFormSetsCannotBeBoughtWhileItLasts(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(stand);
        helper.assertTrue(stand.summon(player, power), "Could not summon the Stand");
        var health = order("attr_set", "minecraft:generic.max_health", 24);
        var flatSpeed = order("attr_set", "minecraft:generic.movement_speed", 0.12);
        var percentSpeed = order("attr/movement_speed", "", 30);
        var luck = order("attr/luck", "", 1);
        for (var order : new TwohOverwriteOrder[] {health, flatSpeed, percentSpeed, luck}) {
            helper.assertValueEqual(TwohOverwriteChecks.check(player, SELF, order).code(), Code.OK, order + " on his own body");
        }

        helper.assertTrue(ConversionMorphs.apply(player, EntityType.WOLF, false), "Could not take the form of a wolf");
        try {
            for (var order : new TwohOverwriteOrder[] {health, flatSpeed}) {
                helper.assertValueEqual(TwohOverwriteChecks.check(player, SELF, order).code(), Code.FORM_DECIDES, order + " in a form");
                TwohSoulEnergy.set(player, SOULS);
                var result = TwohOverwriteWrites.write(player, SELF, new TargetRef(TargetKind.SELF, -1), order);
                helper.assertTrue(result.code() == ResultCode.FORM_DECIDES && TwohSoulEnergy.get(player) == SOULS
                        && OverwriteStates.records(player).isEmpty(), order + " was paid for in a form: " + result);
            }
            // The form leaves a multiplier over its speed alone, and knows no luck.
            double speed = player.getSpeed();
            for (var order : new TwohOverwriteOrder[] {percentSpeed, luck}) {
                helper.assertValueEqual(TwohOverwriteWrites.write(player, SELF, new TargetRef(TargetKind.SELF, -1), order).code(),
                        ResultCode.SUCCESS, order + " in a form");
            }
            ConversionMorphs.refresh(player);
            helper.assertTrue(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) > speed,
                    "The form wrote over a multiplied speed");
        } finally {
            ConversionMorphs.clear(player);
        }
        helper.assertValueEqual(TwohOverwriteChecks.check(player, SELF, health).code(), Code.OK, "After the form");
        helper.succeed();
    }

    private static TwohOverwriteOrder order(String operation, String option, double magnitude) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.SELF, magnitude, "", option, false, null);
    }
}
