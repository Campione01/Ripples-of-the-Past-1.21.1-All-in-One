package rotp.addons.whitealbum;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;

/** What stands off the suit as small cubes, and the armour under which each of them is not drawn. */
public enum WhiteAlbumRaisedPart {
    EARS(EquipmentSlot.HEAD),
    NAPE(EquipmentSlot.CHEST),
    SHOULDERS(EquipmentSlot.CHEST),
    ELBOWS(EquipmentSlot.CHEST),
    KNEES(EquipmentSlot.LEGS, EquipmentSlot.FEET),
    BLADES;

    private final EquipmentSlot[] armor;

    WhiteAlbumRaisedPart(EquipmentSlot... armor) {
        this.armor = armor;
    }

    public boolean shownOn(LivingEntity wearer) {
        for (EquipmentSlot slot : armor) {
            if (isArmored(wearer, slot)) {
                return false;
            }
        }
        return true;
    }

    /** Whether what the wearer has in that slot is drawn as armour. */
    public static boolean isArmored(LivingEntity wearer, EquipmentSlot slot) {
        // HumanoidArmorLayer draws a piece under this condition; a pumpkin, a banner or an elytra is no armour to it.
        return wearer.getItemBySlot(slot).getItem() instanceof ArmorItem piece && piece.getEquipmentSlot() == slot;
    }
}
