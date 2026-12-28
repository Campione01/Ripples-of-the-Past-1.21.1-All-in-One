package rotp.addons.sbrextras.mount;

import java.util.List;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/** Server notifications on NeoForge.EVENT_BUS. Neither event transfers ownership of any item. */
public final class MountEvents {
    private MountEvents() {}

    /** A committed equipment change outside death settlement. */
    public static final class SlotChanged extends Event {
        public final Mob mount;
        public final MountSlot slot;
        private final ItemStack before;
        private final ItemStack after;

        SlotChanged(Mob mount, MountSlot slot, ItemStack before, ItemStack after) {
            this.mount = mount;
            this.slot = slot;
            this.before = before.copy();
            this.after = after.copy();
        }

        public ItemStack before() {
            return before.copy();
        }

        public ItemStack after() {
            return after.copy();
        }
    }

    /** One notification after the wardrobe is cleared, including when mob drops are off. */
    public static final class DeathSettled extends Event {
        public final Mob mount;
        public final boolean mobLoot;
        private final List<ItemStack> contents;

        DeathSettled(Mob mount, boolean mobLoot, List<ItemStack> contents) {
            this.mount = mount;
            this.mobLoot = mobLoot;
            this.contents = contents.stream().map(ItemStack::copy).toList();
        }

        /** Physical stack before settlement. This snapshot is never a second drop or a roster transfer. */
        public ItemStack before(MountSlot slot) {
            return contents.get(slot.index()).copy();
        }
    }
}
