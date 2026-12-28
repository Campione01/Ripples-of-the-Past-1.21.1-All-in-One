package rotp.addons.twoh.client.overwrite;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.HeldItemOfferGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeldItemRowGameTests {
    private HeldItemRowGameTests() {}

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void plateDetailHiddenOnDiamondSword(GameTestHelper helper) {
        var main = OwItems.held(false);
        var off = OwItems.held(true);
        try {
            HeldItemOfferGameTests.withPlate(plate -> {
                OwItems.acceptHeld(held(Items.DIAMOND_SWORD, 1), held(plate, 1));
                helper.assertFalse(listed(true, 0), "Plate detail appeared on a diamond sword before input");
                helper.assertTrue(listed(false, 0), "The sword lost an unrestricted held-item operation");
                helper.assertTrue(listed(true, 1), "The offhand plate lost its detail operation");
                OwItems.acceptHeld(held(plate, 2), null);
                helper.assertFalse(listed(true, 0), "Plate detail appeared on a stack of two plates");
                helper.assertFalse(listed(true, 1), "The empty offhand kept a stale plate operation");
            });
        } finally {
            OwItems.acceptHeld(main, off);
        }
        helper.succeed();
    }

    private static OwItems.Held held(Item item, int count) {
        return new OwItems.Held(Component.empty(), BuiltInRegistries.ITEM.getKey(item), count, 0, 0, "common",
                List.of(), 1, null, OwItems.Props.NONE, new ItemStack(item, count));
    }

    private static boolean listed(boolean plate, int row) {
        var source = HeldItemOfferGameTests.operation(plate);
        var op = new OwModel.OpDef(0, source.id(), OwCodes.Group.ITEM, OwCodes.Kind.EVENT, OwRows.targetBits(source),
                null, List.of(), List.of(), source);
        return CorpseOps.listed(op, false, OwModel.T_ITEM, OwCodes.TargetKind.HELD, row);
    }
}
