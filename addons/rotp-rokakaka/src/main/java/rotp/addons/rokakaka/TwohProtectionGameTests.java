package rotp.addons.rokakaka;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohProtectionGameTests {
    private static final List<String> SCARCE = List.of("rokakaka_fruit", "new_rokakaka_fruit", "rokakaka_pit",
            "rokakaka_branch", "mutated_rokakaka_branch", "rokakaka_6251_vial");

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.parse("rotp_twoh:overwrite/" + path));
    }

    @GameTest(template = "empty")
    public static void scarceItemsHaveEpicRarity(GameTestHelper h) {
        for (var path : SCARCE) {
            h.assertTrue(Content.item(path).getDefaultInstance().getRarity() == Rarity.EPIC, path);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void allTagsLoad(GameTestHelper h) {
        for (var path : SCARCE) {
            var item = Content.item(path).getDefaultInstance();
            for (var group : List.of("not_creatable", "never_consumed_forbidden", "form_forbidden")) {
                h.assertTrue(item.is(tag(group)), "Missing " + path + " in " + group);
            }
        }
        var blocks = TagKey.create(Registries.BLOCK, ResourceLocation.parse("rotp_twoh:overwrite/form_forbidden"));
        for (var path : List.of("rokakaka_sapling", "rokakaka_tree_lower", "rokakaka_tree_upper", "potted_rokakaka",
                "grafted_orchard_branch", "wall_eyes_ridge", "wall_eyes_soil", "wall_eyes_burial_soil",
                "higashikata_shrine_stone")) {
            h.assertTrue(Content.block(path).defaultBlockState().is(blocks), path);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pottedRokakakaEpicAndNotCreatable(GameTestHelper h) {
        var pot = Content.item("potted_rokakaka").getDefaultInstance();
        h.assertTrue(pot.getRarity() == Rarity.EPIC && pot.is(tag("not_creatable")) && pot.is(tag("form_forbidden")),
                "Portable plant is a scarce fruit source");
        h.succeed();
    }
}
