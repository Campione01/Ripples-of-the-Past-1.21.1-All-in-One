package rotp.addons.sbrextras.cigarettes;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class CigarettePackItem extends Item {
    public static final int CAPACITY = 16;

    CigarettePackItem(Properties properties) {
        super(properties);
    }

    public static int count(ItemStack pack) {
        return pack.getOrDefault(CigarettesFeature.COUNT.get(), 0);
    }

    private static void change(ItemStack pack, int delta, Player player) {
        pack.set(CigarettesFeature.COUNT.get(), count(pack) + delta);
        player.playSound(delta > 0 ? SoundEvents.BUNDLE_INSERT : SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.2F);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack pack = player.getItemInHand(hand);
        if (count(pack) == 0) {
            return InteractionResultHolder.fail(pack);
        }
        if (!level.isClientSide()) {
            change(pack, -1, player);
            player.getInventory().placeItemBackInInventory(CigarettesFeature.CIGARETTE.toStack());
        }
        return InteractionResultHolder.sidedSuccess(pack, level.isClientSide());
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack pack, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
            return false;
        }
        if (slot.hasItem()) {
            return insert(pack, slot.getItem(), player);
        }
        if (count(pack) == 0 || !slot.safeInsert(CigarettesFeature.CIGARETTE.toStack()).isEmpty()) {
            return false;
        }
        change(pack, -1, player);
        return true;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack pack, ItemStack carried, Slot slot,
            ClickAction action, Player player, SlotAccess cursor) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
            return false;
        }
        if (!carried.isEmpty()) {
            return insert(pack, carried, player);
        }
        if (count(pack) == 0 || !cursor.set(CigarettesFeature.CIGARETTE.toStack())) {
            return false;
        }
        change(pack, -1, player);
        return true;
    }

    private static boolean insert(ItemStack pack, ItemStack single, Player player) {
        if (count(pack) >= CAPACITY || !single.is(CigarettesFeature.CIGARETTE) || CigaretteItem.isLit(single)) {
            return false;
        }
        single.shrink(1);
        change(pack, 1, player);
        return true;
    }
}
