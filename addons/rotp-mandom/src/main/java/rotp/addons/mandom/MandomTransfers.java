package rotp.addons.mandom;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.ShoulderRidingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import rotp.addons.mandom.mixin.CompoundContainerAccess;
import rotp.addons.mandom.mixin.HorseInventoryMenuAccess;
import rotp.addons.mandom.state.MandomRewindService;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = MandomAddon.MOD_ID)
public final class MandomTransfers {
    private record Origin(Object owner, Object argument) {}

    private static final ThreadLocal<Origin> ORIGIN = new ThreadLocal<>();
    private static final ThreadLocal<Object> PLACER = new ThreadLocal<>();
    private static final ThreadLocal<Object> SPILLER = new ThreadLocal<>();

    private MandomTransfers() {}

    @SubscribeEvent
    public static void pickedUp(ItemEntityPickupEvent.Post event) {
        move(event.getItemEntity(), event.getPlayer());
    }

    // NeoForge captures tosses and death drops before it asks listeners. At that
    // point they have no independent lifetime and the event can still be canceled.
    public static void dropped(Object source, ItemEntity item) {
        if (item != null && item.isAddedToLevel()) {
            move(source, item);
        }
    }

    // XP awards and inventory spills pass a position or stack down to vanilla,
    // losing their owner. Match the very same argument to exclude nested effects.
    public static void withOrigin(Object owner, Object argument, Runnable operation) {
        Origin previous = ORIGIN.get();
        ORIGIN.set(new Origin(owner, argument));
        try {
            operation.run();
        } finally {
            if (previous == null) {
                ORIGIN.remove();
            } else {
                ORIGIN.set(previous);
            }
        }
    }

    public static void received(Object argument, Entity recipient) {
        Origin origin = ORIGIN.get();
        if (origin != null && origin.argument() == argument) {
            move(origin.owner(), recipient);
        }
    }

    // While a player uses an item or a dispenser fires, what joins is made from what they used: a boat, a painting, a mob
    // from its egg. A stack that falls meanwhile is a block's or has its own report.
    public static <T> T placing(Object placer, Supplier<T> use) {
        return during(PLACER, placer, use);
    }

    // While something breaks that lets its stacks fall without a word whose they were.
    public static void spilling(Object owner, Runnable breaking) {
        during(SPILLER, owner, () -> {
            breaking.run();
            return null;
        });
    }

    private static <T> T during(ThreadLocal<Object> role, Object holder, Supplier<T> work) {
        Object previous = role.get();
        role.set(holder);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                role.remove();
            } else {
                role.set(previous);
            }
        }
    }

    public static void joined(Entity entity) {
        if (entity instanceof ItemEntity) {
            move(SPILLER.get(), entity);
        } else if (!(entity instanceof ExperienceOrb || entity instanceof Player || entity instanceof StandEntity)) {
            move(PLACER.get(), entity);
        }
        shoulder(entity);
    }

    // A bird that sits down on a shoulder leaves the level, and one that gets off joins it. At both moments the player has
    // its data.
    public static void shoulder(Entity bird) {
        if (bird instanceof ShoulderRidingEntity && bird.level() instanceof ServerLevel level
                && MandomRewindService.recording(level)) {
            for (Player player : level.players()) {
                if (isOf(player.getShoulderEntityLeft(), bird) || isOf(player.getShoulderEntityRight(), bird)) {
                    move(bird, player);
                }
            }
        }
    }

    private static boolean isOf(CompoundTag shoulder, Entity bird) {
        return shoulder.hasUUID(Entity.UUID_TAG) && shoulder.getUUID(Entity.UUID_TAG).equals(bird.getUUID());
    }

    public static void move(Object from, Object to) {
        if (from == null || to == null || from == to) {
            return;
        }
        Level source = levelOf(from);
        Level destination = levelOf(to);
        Level level = source != null ? source : destination;
        if (level instanceof ServerLevel && (destination == null || destination == level)) {
            MandomRewindService.link(level, from, to);
        }
    }

    private static Level levelOf(Object owner) {
        if (owner instanceof Entity entity) {
            return entity.level();
        }
        return owner instanceof BlockEntity block ? block.getLevel() : null;
    }

    // A combined chest forwards an index to exactly one half. Its capability can have
    // been requested on the other half, so the queried block alone is insufficient.
    public static Object owner(Container inventory, int index) {
        while (inventory instanceof CompoundContainerAccess pair) {
            Container first = pair.rotpMandom$first();
            int size = first.getContainerSize();
            if (index < size) {
                inventory = first;
            } else {
                index -= size;
                inventory = pair.rotpMandom$second();
            }
        }
        if (inventory instanceof Inventory playerInventory) {
            return playerInventory.player;
        }
        return inventory instanceof BlockEntity || inventory instanceof Entity ? inventory : null;
    }

    public static Object owner(IItemHandler handler, int index, Object fallback) {
        if (handler instanceof InvWrapper wrapper) {
            Object actual = owner(wrapper.getInv(), index);
            if (actual != null) {
                return actual;
            }
        }
        return fallback;
    }

    public record WatchedSlot(Slot slot, Object owner, ItemStack before) {}

    public static List<WatchedSlot> beforeClick(AbstractContainerMenu menu, int index,
            int button, ClickType type, Player player) {
        if (!(player.level() instanceof ServerLevel level) || !MandomRewindService.recording(level)
                || type == ClickType.CLONE
                || type == ClickType.QUICK_CRAFT && AbstractContainerMenu.getQuickcraftHeader(button) != 2) {
            return List.of();
        }
        // Shift move, collection and the final drag can mutate several slots in place.
        boolean multiple = type == ClickType.QUICK_MOVE || type == ClickType.PICKUP_ALL
                || type == ClickType.QUICK_CRAFT;
        if (!multiple && (index < 0 || index >= menu.slots.size())) {
            return List.of();
        }
        List<WatchedSlot> watched = new ArrayList<>();
        for (int i = multiple ? 0 : index, end = multiple ? menu.slots.size() : index + 1; i < end; i++) {
            Slot slot = menu.slots.get(i);
            if (slot.container == player.getInventory()) {
                continue;
            }
            Object owner = menuOwner(menu, slot);
            if (owner != null && owner != player) {
                watched.add(new WatchedSlot(slot, owner, slot.getItem().copy()));
            }
        }
        return watched;
    }

    private static Object menuOwner(AbstractContainerMenu menu, Slot slot) {
        if (menu instanceof HorseInventoryMenuAccess access) {
            AbstractHorse horse = access.rotpMandom$horse();
            if (slot.container == horse.getInventory() || slot.container == horse.getBodyArmorAccess()) {
                return horse;
            }
        }
        if (slot instanceof SlotItemHandler handler) {
            return owner(handler.getItemHandler(), slot.getSlotIndex(), null);
        }
        return owner(slot.container, slot.getSlotIndex());
    }

    public static void afterClick(List<WatchedSlot> watched, Player player) {
        for (WatchedSlot entry : watched) {
            ItemStack after = entry.slot().getItem();
            ItemStack before = entry.before();
            if (ItemStack.matches(before, after)) {
                continue;
            }
            boolean replaced = !ItemStack.isSameItemSameComponents(before, after);
            if (!before.isEmpty() && (replaced || before.getCount() > after.getCount())) {
                move(entry.owner(), player);
            }
            if (!after.isEmpty() && (replaced || after.getCount() > before.getCount())) {
                move(player, entry.owner());
            }
        }
    }
}
