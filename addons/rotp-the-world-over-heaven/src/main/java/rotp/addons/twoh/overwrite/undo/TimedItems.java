package rotp.addons.twoh.overwrite.undo;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.StackContents;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.ItemLook;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;

/**
 * Items that were made for a time, or have another picture for a time. What they were made of comes back at its end wherever they
 * are; they themselves go where they are next seen: on the ground, with a player, in what he has open. What was used up by then
 * stays used up. A picture whose time is over is taken off there too.
 */
public final class TimedItems {
    private static final int LOOK_TICKS = 20;
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    /** The game time in ticks at which the item is gone. */
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> END =
            COMPONENTS.registerComponentType("made_until", builder -> builder
                    .persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));

    private TimedItems() {}

    /**
     * @param others what else ends on a stack that this drop or player has: it changes the stack in place, down to nothing if it
     *               goes, and says whether it changed anything
     */
    public static void register(IEventBus modBus, IEventBus gameBus, BiPredicate<Entity, ItemStack> others) {
        COMPONENTS.register(modBus);
        gameBus.addListener(EntityTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof ItemEntity drop && drop.tickCount % LOOK_TICKS == 0 && !drop.level().isClientSide) {
                look(drop, stack -> settle(stack, drop.level().getGameTime()) | others.test(drop, stack));
            }
        });
        gameBus.addListener(PlayerTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && player.tickCount % LOOK_TICKS == 0) {
                look(player, stack -> settle(stack, player.level().getGameTime()) | others.test(player, stack));
            }
        });
    }

    /** @param end the game time in ticks at which it is gone */
    public static void mark(ItemStack made, long end) {
        made.set(END.get(), end);
    }

    private static boolean settle(ItemStack stack, long gameTime) {
        Long end = stack.get(END.get());
        return end != null && gameTime >= end && takeAway(stack) || ItemLook.takeOffWhenOver(stack, gameTime);
    }

    /** A box somebody keeps his things in stays until he has taken them out. */
    public static boolean takeAway(ItemStack made) {
        if (!StackContents.of(made).isEmpty()) return false;
        made.setCount(0);
        return true;
    }

    /** {@code changes} as in {@link #register}. */
    public static void look(ItemEntity drop, Predicate<ItemStack> changes) {
        // Only another stack is sent to those who see the drop.
        ItemStack left = drop.getItem().copy();
        if (!changes.test(left)) return;
        if (left.isEmpty()) drop.discard();
        else drop.setItem(left);
    }

    /** All that he carries, and what lies in what he has open. {@code changes} as in {@link #register}. */
    public static void look(ServerPlayer player, Predicate<ItemStack> changes) {
        // His own cells are among them as long as no menu leaves them out.
        for (Slot slot : player.containerMenu.slots) {
            if (!changes.test(slot.getItem())) continue;
            if (slot.getItem().isEmpty()) slot.set(ItemStack.EMPTY);
            else slot.setChanged();
        }
        if (changes.test(player.containerMenu.getCarried()) && player.containerMenu.getCarried().isEmpty()) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        look(player.getInventory(), changes);
        CuriosSlotOverwrites.worn(player).forEach(changes::test);
    }

    /** {@code changes} as in {@link #register}. */
    public static void look(Container container, Predicate<ItemStack> changes) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (changes.test(container.getItem(slot)) && container.getItem(slot).isEmpty()) container.setItem(slot, ItemStack.EMPTY);
        }
    }
}
