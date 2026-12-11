package rotp.addons.twoh.gametest;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohItems;

/**
 * R773 G6-D4: with The World summoned every right click went to its punch and guard, so the diary never opened and its
 * ascension hold ("summon The World and hold use") never began. The diary opts into the core's tag of items that keep their
 * right click while the Stand is out; the add-on names the tag by its ID, so it needs no newer core and an older one simply
 * never reads it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohStandOutUseGameTests {
    private static final TagKey<Item> USABLE_WITH_STAND_OUT = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "usable_with_stand_out"));

    private TwohStandOutUseGameTests() {}

    @GameTest(template = "empty")
    public static void dioDiaryKeepsItsRightClickWithTheWorldOut(GameTestHelper helper) {
        helper.assertTrue(new ItemStack(TwohItems.DIO_DIARY.get()).is(USABLE_WITH_STAND_OUT),
                "rotp_twoh:dio_diary is not in jojo_ripples:usable_with_stand_out: with The World out its right click"
                        + " is the Stand's punch and guard, and the ascension hold cannot start");
        helper.assertTrue(!new ItemStack(TwohItems.DIARY_PAGE.get()).is(USABLE_WITH_STAND_OUT),
                "A loose diary page has no use of its own and must not take the right click from The World");
        helper.succeed();
    }
}
