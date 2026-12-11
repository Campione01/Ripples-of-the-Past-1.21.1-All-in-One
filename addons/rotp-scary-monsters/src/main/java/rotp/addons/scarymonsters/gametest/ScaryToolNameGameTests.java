package rotp.addons.scarymonsters.gametest;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.addons.scarymonsters.tool.DinosaurizedNames;

/** F1's two common mixins on a server: the name prefix (design 6.3) and the anvil's rename test. */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryToolNameGameTests {
    private static final int TIMEOUT = 110 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryToolNameGameTests() {}

    // The server's names (death messages, chat item links) carry the prefix; the item's data does not.
    @GameTest(template = "empty", batch = "scary_f1_name", timeoutTicks = TIMEOUT)
    public static void aDinosaurizedToolIsNamedWithThePrefixOnTheServer(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "Name", f -> {
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            Component vanilla = sword.getHoverName();
            ScaryToolGameTests.apply(f, sword);
            requirePrefixed(f, sword.getHoverName(), vanilla, "a default sword");
            f.helper.assertTrue(!sword.has(DataComponents.CUSTOM_NAME) && !sword.has(DataComponents.ITEM_NAME),
                    "The prefix was written into the item");
            var named = new ItemStack(Items.IRON_PICKAXE);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Molar"));
            ScaryToolGameTests.apply(f, named);
            requirePrefixed(f, named.getHoverName(), Component.literal("Molar"), "a custom-named pickaxe");
            f.helper.assertTrue(DinosaurTools.remove(f.owner, sword).isEmpty() && sword.getHoverName().equals(vanilla),
                    "A reverted sword kept its prefix");
            f.helper.succeed();
        });
    }

    // The client's rename field holds the name without the prefix (AnvilNameMixin); the menu must compare like it.
    @GameTest(template = "empty", batch = "scary_f1_anvil", timeoutTicks = TIMEOUT)
    public static void theAnvilRenamesADinosaurizedToolOnlyWhenTheNameChanges(GameTestHelper helper) {
        ScaryToolGameTests.run(helper, "Anvil", f -> {
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Rex"));
            ScaryToolGameTests.apply(f, sword);
            var menu = new AnvilMenu(0, f.owner.getInventory());
            menu.getSlot(0).set(sword);
            menu.setItemName("Rex");
            f.helper.assertTrue(menu.getSlot(2).getItem().isEmpty() && menu.getCost() == 0,
                    "The anvil offered to rename an unchanged name for " + menu.getCost());
            menu.setItemName("Tooth");
            var renamed = menu.getSlot(2).getItem();
            f.helper.assertTrue(!renamed.isEmpty() && renamed.has(DataComponents.CUSTOM_NAME)
                            && "Tooth".equals(renamed.get(DataComponents.CUSTOM_NAME).getString())
                            && DinosaurTools.isDinosaurized(renamed) && menu.getCost() == 1,
                    "A new name was not given for one level: " + renamed);
            f.helper.succeed();
        });
    }

    private static void requirePrefixed(Fixture f, Component name, Component original, String what) {
        f.helper.assertTrue(name.getContents() instanceof TranslatableContents contents
                        && DinosaurizedNames.NAME_KEY.equals(contents.getKey()) && contents.getArgs().length == 2
                        && contents.getArgs()[0] instanceof Component prefix
                        && prefix.getContents() instanceof TranslatableContents prefixText
                        && DinosaurizedNames.PREFIX_KEY.equals(prefixText.getKey())
                        && prefix.getStyle().getColor() != null
                        && prefix.getStyle().getColor().getValue() == DinosaurizedNames.PREFIX_RGB
                        && original.equals(contents.getArgs()[1])
                        && DinosaurizedNames.plain(name).equals(original),
                "Wrong dinosaurized name for " + what + ": " + name);
    }
}
