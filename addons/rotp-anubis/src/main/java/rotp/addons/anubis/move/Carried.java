package rotp.addons.anubis.move;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.ledger.SpiritLedger;

/**
 * What a player carried at a mark. A rewind leaves out of its own images whatever no Stand can touch, so only this tells where the
 * spirit's sword was then, and what lay then where its sword lies now.
 *
 * @param mark of the {@link HostTrail}
 * @param inventory as {@link Inventory#save} writes it
 * @param homeSlot the slot in it with the spirit's sword, or {@link #NO_SLOT}
 */
record Carried(int mark, ListTag inventory, int homeSlot) {
    static final Codec<Carried> CODEC = CompoundTag.CODEC.xmap(Carried::load, Carried::save);
    static final int NO_SLOT = -1;
    private static final String MARK = "mark";
    private static final String INVENTORY = "inventory";
    private static final String HOME_SLOT = "home_slot";

    static Carried by(ServerPlayer player, int mark) {
        Inventory inventory = player.getInventory();
        return new Carried(mark, inventory.save(new ListTag()), slotOfHome(player));
    }

    static Carried load(CompoundTag saved) {
        return new Carried(saved.getInt(MARK), saved.getList(INVENTORY, Tag.TAG_COMPOUND), saved.getInt(HOME_SLOT));
    }

    CompoundTag save() {
        CompoundTag saved = new CompoundTag();
        saved.putInt(MARK, mark);
        saved.put(INVENTORY, inventory);
        saved.putInt(HOME_SLOT, homeSlot);
        return saved;
    }

    /** What lay in this slot, made anew. */
    ItemStack in(int slot, Player player) {
        Inventory then = new Inventory(player);
        then.load(inventory);
        return then.getItem(slot);
    }

    /** Where this player has the sword the spirit lives in now. */
    static int slotOfHome(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (isHome(player.server, inventory.getItem(slot))) {
                return slot;
            }
        }
        return NO_SLOT;
    }

    /** Of a broken one the half with the grip is the sword: the point may lie anywhere and says nothing about who has it. */
    static boolean isHome(MinecraftServer server, ItemStack stack) {
        SwordIdentity identity = SwordStacks.identity(stack);
        return identity != null && identity.part() != SwordPart.POINT
                && SpiritLedger.get(server).judge(identity) == SpiritLedger.Verdict.HOME;
    }
}
