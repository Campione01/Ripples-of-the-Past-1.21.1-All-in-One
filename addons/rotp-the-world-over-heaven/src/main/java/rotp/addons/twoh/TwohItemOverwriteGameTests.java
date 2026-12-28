package rotp.addons.twoh;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteOrder.GrantChoice;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemOverwriteGameTests {
    private TwohItemOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void b46MealPreparationReportsNotEdibleForHeldProjectiles(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var stack = new ItemStack(Items.SNOWBALL);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var target = TwohItemWriteTarget.capture(player, TargetKind.HELD_MAIN, null);
        var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("item_meal"));
        var grant = new GrantChoice(List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1)),
                200, false);

        var prepared = TwohItemOverwrite.prepare(player, target, null, definition, 0, "", grant, null);
        helper.assertTrue(prepared.code() == Code.NOT_EDIBLE && prepared.cost() == 0
                && prepared.need() == null && prepared.plan() == null,
                "Held projectile meal should report NOT_EDIBLE without a quote or replacement");
        helper.assertTrue(target.current(player, null) == stack, "Meal preparation changed the held stack");
        helper.succeed();
    }
}
