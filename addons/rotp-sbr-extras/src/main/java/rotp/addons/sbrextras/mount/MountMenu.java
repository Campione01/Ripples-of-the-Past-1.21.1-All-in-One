package rotp.addons.sbrextras.mount;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import rotp.addons.sbrextras.FeatureState;

/** The shared portion of vanilla horse menus and the pig menu. Pages never rebuild the slot list. */
public final class MountMenu {
    public static final int INVENTORY = 0;
    public static final int APPEARANCE = 1;

    public interface Host {
        @Nullable MountMenu extras$wardrobe();
    }

    @FunctionalInterface
    public interface Move {
        boolean into(ItemStack stack, int start, int end, boolean reverse);
    }

    private final AbstractContainerMenu menu;
    private final Mob mount;
    private final Player player;
    private final int playerStart;
    private final int wardrobeStart;
    private boolean appearance;

    public MountMenu(AbstractContainerMenu menu, Inventory inventory, Mob mount, Consumer<Slot> addSlot) {
        this.menu = menu;
        this.mount = mount;
        this.player = inventory.player;
        this.appearance = mount instanceof Pig;
        wardrobeStart = menu.slots.size();
        playerStart = wardrobeStart - Inventory.INVENTORY_SIZE;
        // The menu's full stacks must never overwrite the client's projected tracking data.
        ItemStackHandler items = mount.level().isClientSide()
                ? new ItemStackHandler(MountSlot.ORDER.size()) : mount.getData(MountFeature.WARDROBE);
        for (MountSlot slot : MountSlot.ORDER) {
            addSlot.accept(new WardrobeSlot(items, slot));
        }
    }

    @Nullable
    public static MountMenu of(AbstractContainerMenu menu) {
        return menu instanceof Host host ? host.extras$wardrobe() : null;
    }

    /** Preserve vanilla backing storage and indices while the two pages share screen space. */
    public static Slot chestSlot(Host host, Slot original) {
        return new Slot(original.container, original.getContainerSlot(), original.x, original.y) {
            @Override
            public boolean isActive() {
                MountMenu menu = host.extras$wardrobe();
                return menu == null || !menu.appearance();
            }

            @Override
            public boolean mayPickup(Player player) {
                // Vanilla double-click collection visits inactive slots too.
                return isActive();
            }
        };
    }

    public boolean appearance() {
        return appearance;
    }

    public boolean selectPage(int page) {
        if (page != APPEARANCE && page != INVENTORY) {
            return false;
        }
        appearance = page == APPEARANCE;
        return true;
    }

    public Slot slot(MountSlot slot) {
        return menu.getSlot(wardrobeStart + slot.index());
    }

    public boolean visible(MountSlot slot) {
        boolean occupied = slot(slot).hasItem();
        boolean compatible = MountWardrobe.accepts(mount, slot, menu.getCarried())
                || MountWardrobe.accepts(mount, slot, player.getMainHandItem())
                || MountWardrobe.accepts(mount, slot, player.getOffhandItem());
        FeatureState state = FeatureState.get(mount.level());
        return state == null ? occupied || compatible : state.showSlot(slot.feature(), occupied, compatible);
    }

    public boolean hasVisibleSlot() {
        return MountSlot.ORDER.stream().anyMatch(this::visible);
    }

    /** Only the original player inventory is a target when taking gear out of vanilla horse slots. */
    public int playerEnd() {
        return wardrobeStart;
    }

    /** Null leaves an ordinary inventory operation to the original horse menu. */
    @Nullable
    public ItemStack quickMove(int index, Move move) {
        if (index < playerStart || index >= wardrobeStart + MountSlot.ORDER.size()) {
            return null;
        }
        Slot source = menu.getSlot(index);
        ItemStack original = source.getItem().copy();
        if (original.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (index < wardrobeStart) {
            var match = MountWardrobe.slotFor(mount, original);
            if (match.isPresent()) {
                Slot target = slot(match.get());
                if (target.hasItem()) {
                    return ItemStack.EMPTY;
                }
                ItemStack piece = source.remove(1);
                target.setByPlayer(piece);
                source.onTake(player, piece);
                return original;
            }
            if (!appearance) {
                return null;
            }
        }
        ItemStack rest = original.copy();
        boolean moved;
        if (index >= wardrobeStart) {
            moved = move.into(rest, playerStart, wardrobeStart, true);
        } else {
            // A shift-click on this page must not put anything in a hidden chest.
            int hotbar = wardrobeStart - 9;
            moved = index < hotbar ? move.into(rest, hotbar, wardrobeStart, false)
                    : move.into(rest, playerStart, hotbar, false);
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        source.setByPlayer(rest.isEmpty() ? ItemStack.EMPTY : rest);
        source.onTake(player, original.copyWithCount(original.getCount() - rest.getCount()));
        return original;
    }

    private final class WardrobeSlot extends SlotItemHandler {
        private final MountSlot part;

        WardrobeSlot(ItemStackHandler items, MountSlot part) {
            super(items, part.index(), 89 + 18 * part.index(), 36);
            this.part = part;
        }

        @Override
        public boolean isActive() {
            return appearance && visible(part);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return MountWardrobe.accepts(mount, part, stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return 1;
        }
    }
}
