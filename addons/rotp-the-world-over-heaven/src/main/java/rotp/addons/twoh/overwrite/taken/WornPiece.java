package rotp.addons.twoh.overwrite.taken;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;
import rotp.core.util.functions.ItemUtil;
import top.theillusivec4.curios.api.CuriosApi;

/** One worn piece, blocking shield or totem as a hit found it, compared again after the hit. */
final class WornPiece {
    @Nullable private final EquipmentSlot slot;
    private final ItemStack live;
    private final ItemStack whole;
    private final boolean totem;
    private int count;
    private int damage;

    WornPiece(@Nullable EquipmentSlot slot, ItemStack live, boolean totem) {
        this.slot = slot;
        this.live = live;
        this.totem = totem;
        whole = live.copyWithCount(1);
        count = live.getCount();
        damage = live.getDamageValue();
    }

    static List<WornPiece> armour(ServerPlayer player) {
        List<WornPiece> worn = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (slot.isArmor() && stack.isDamageableItem()) worn.add(new WornPiece(slot, stack, false));
        }
        for (ItemStack stack : curios(player)) {
            if (stack.isDamageableItem()) worn.add(new WornPiece(null, stack, false));
        }
        return worn;
    }

    static List<ItemStack> curios(ServerPlayer player) {
        return CuriosSlotOverwrites.loaded() ? Curios.worn(player) : List.of();
    }

    boolean is(ItemStack stack) {
        return live == stack;
    }

    /** What the piece lost since it was last compared goes to this blow, or to nobody. */
    void compare(@Nullable TakenHit hit) {
        if (live.getCount() < count) {
            // An empty stack hides its item, and one that was only moved is empty too, but below its last point.
            ItemStack wreck = ItemUtil.copyEmpty(live, 1);
            boolean broken = wreck.is(whole.getItem()) && wreck.isDamageableItem() && wreck.getDamageValue() >= wreck.getMaxDamage();
            if (hit != null && (totem || broken)) hit.gear().lose(slot, whole.copy(), damage, PieceMark.of(wreck));
        } else if (hit != null && live.getDamageValue() > damage) {
            hit.gear().wear(live, live.getDamageValue() - damage);
        }
        count = live.getCount();
        damage = live.getDamageValue();
    }

    private static final class Curios {
        static List<ItemStack> worn(ServerPlayer player) {
            return CuriosApi.getCuriosInventory(player).map(inventory -> {
                List<ItemStack> worn = new ArrayList<>();
                var equipped = inventory.getEquippedCurios();
                for (int slot = 0; slot < equipped.getSlots(); slot++) {
                    if (!equipped.getStackInSlot(slot).isEmpty()) worn.add(equipped.getStackInSlot(slot));
                }
                return worn;
            }).orElseGet(List::of);
        }
    }
}
