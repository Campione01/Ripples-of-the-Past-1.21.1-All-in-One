package rotp.addons.whitealbum;

import java.util.EnumSet;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(WhiteAlbumAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhiteAlbumSuitArmorGameTests {
    private WhiteAlbumSuitArmorGameTests() {}

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_suit_armor")
    public static void armorTakesThePlaceOfWhatStandsOffTheSuit(GameTestHelper helper) {
        LivingEntity wearer = helper.spawn(EntityType.ARMOR_STAND, 1, 2, 1);
        hides(helper, wearer, EquipmentSlot.HEAD, Items.IRON_HELMET, EnumSet.of(WhiteAlbumRaisedPart.EARS));
        hides(helper, wearer, EquipmentSlot.CHEST, Items.IRON_CHESTPLATE,
                EnumSet.of(WhiteAlbumRaisedPart.NAPE, WhiteAlbumRaisedPart.SHOULDERS, WhiteAlbumRaisedPart.ELBOWS));
        hides(helper, wearer, EquipmentSlot.LEGS, Items.IRON_LEGGINGS, EnumSet.of(WhiteAlbumRaisedPart.KNEES));
        hides(helper, wearer, EquipmentSlot.FEET, Items.IRON_BOOTS, EnumSet.of(WhiteAlbumRaisedPart.KNEES));
        Set<WhiteAlbumRaisedPart> none = EnumSet.noneOf(WhiteAlbumRaisedPart.class);
        hides(helper, wearer, EquipmentSlot.HEAD, Items.CARVED_PUMPKIN, none);
        hides(helper, wearer, EquipmentSlot.HEAD, Items.WHITE_BANNER, none);
        hides(helper, wearer, EquipmentSlot.CHEST, Items.ELYTRA, none);
        // The suit's outer trousers make way for leggings alone: boots stand further off the leg than they do.
        wearer.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        helper.assertFalse(WhiteAlbumRaisedPart.isArmored(wearer, EquipmentSlot.LEGS), "boots taken for leggings");
        wearer.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        helper.assertTrue(WhiteAlbumRaisedPart.isArmored(wearer, EquipmentSlot.LEGS), "leggings not taken for armour");
        helper.succeed();
    }

    private static void hides(GameTestHelper helper, LivingEntity wearer, EquipmentSlot slot, Item item,
            Set<WhiteAlbumRaisedPart> expected) {
        wearer.setItemSlot(slot, new ItemStack(item));
        Set<WhiteAlbumRaisedPart> hidden = EnumSet.noneOf(WhiteAlbumRaisedPart.class);
        for (WhiteAlbumRaisedPart part : WhiteAlbumRaisedPart.values()) {
            if (!part.shownOn(wearer)) {
                hidden.add(part);
            }
        }
        wearer.setItemSlot(slot, ItemStack.EMPTY);
        helper.assertTrue(hidden.equals(expected), item + " hides " + hidden + ", not " + expected);
    }
}
