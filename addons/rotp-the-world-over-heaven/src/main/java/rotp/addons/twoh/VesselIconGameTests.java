package rotp.addons.twoh;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.IconItems;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionResult.Kind;

/**
 * R775 RB-20: a block or item vessel row drew the page's skull glyph, because its type was the falling_block or item
 * entity, which no item stands for. The row now names the vessel's own item, and the page draws it. An item whose id is
 * also an entity's (a potion, raw chicken) is drawn as the item, not as the entity's stand-in or portrait.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VesselIconGameTests {
    private VesselIconGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void vesselRowsDrawTheirBlockOrItem(GameTestHelper helper) {
        expect(helper, Kind.BLOCK, "hay_block", "minecraft:item/hay_block", Items.HAY_BLOCK);
        expect(helper, Kind.BLOCK, "chest", "minecraft:item/chest", Items.CHEST);
        // a block whose item has another id
        expect(helper, Kind.BLOCK, "wall_torch", "minecraft:item/torch", Items.TORCH);
        expect(helper, Kind.ITEM, "iron_sword", "minecraft:item/iron_sword", Items.IRON_SWORD);
        // the plain potion, not the splash potion that stands for the thrown potion entity minecraft:potion
        expect(helper, Kind.ITEM, "potion", "minecraft:item/potion", Items.POTION);
        // raw chicken, which the page would otherwise draw as the chicken itself
        expect(helper, Kind.ITEM, "chicken", "minecraft:item/chicken", Items.CHICKEN);
        // fire has no item: the row keeps the block's id and the page its glyph
        expect(helper, Kind.BLOCK, "fire", "minecraft:fire", null);
        // a creature keeps its entity type, which the page draws as a portrait before it looks for an item
        expect(helper, Kind.CREATURE, "zombie", "minecraft:zombie", null);
        expect(helper, Kind.OBJECT, "armor_stand", "minecraft:armor_stand", Items.ARMOR_STAND);
        helper.assertTrue(IconItems.of(vanilla("falling_block")) == null && IconItems.of(vanilla("item")) == null,
                "the types the rows sent before now have an item, so this test no longer shows the fault");
        helper.assertTrue(IconItems.of(vanilla("wall_torch")) == Items.TORCH,
                "the page finds no item for a block id whose item has another id");
        helper.assertTrue(IconItems.of(vanilla("boat")) == Items.OAK_BOAT
                        && IconItems.of(vanilla("minecart")) == Items.MINECART
                        && IconItems.of(vanilla("potion")) == Items.SPLASH_POTION
                        && IconItems.of(vanilla("lightning_bolt")) == null,
                "an entity without a portrait lost the item that stands for it");
        helper.succeed();
    }

    private static void expect(GameTestHelper helper, Kind kind, String id, String type, Item icon) {
        ResourceLocation sent = TwohOverwriteView.vesselType(new ConversionResult(kind, vanilla(id)));
        helper.assertTrue(sent.toString().equals(type) && IconItems.of(sent) == icon,
                kind + " " + id + " vessel row sends " + sent + ", drawn as " + IconItems.of(sent));
        if (kind == Kind.BLOCK || kind == Kind.ITEM) {
            // the page draws an entity's portrait or stand-in before it looks for an item
            helper.assertTrue(BuiltInRegistries.ENTITY_TYPE.getOptional(sent).isEmpty(),
                    kind + " " + id + " vessel row sends an entity type: " + sent);
        }
    }

    private static ResourceLocation vanilla(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }
}
