package rotp.addons.twoh.overwrite.taken;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The number a worn piece carries while a blow remembers its wear, so that the wear goes back to that piece and to no
 * other, wherever it lies by then. It has no disk codec: it never outlives the session.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
final class PieceMark {
    private static final DataComponentType<Integer> TYPE =
            DataComponentType.<Integer>builder().networkSynchronized(ByteBufCodecs.VAR_INT).build();
    private static final double DROPPED_WITHIN_BLOCKS = 16;
    private static int last;

    private PieceMark() {}

    @SubscribeEvent
    static void onRegister(RegisterEvent event) {
        event.register(Registries.DATA_COMPONENT_TYPE, TheWorldOverHeavenAddon.id("worn_piece"), () -> TYPE);
    }

    static int put(ItemStack stack) {
        Integer known = stack.get(TYPE);
        if (known != null) return known;
        stack.set(TYPE, ++last);
        return last;
    }

    static int of(ItemStack stack) {
        return stack.getOrDefault(TYPE, 0);
    }

    static void remove(ItemStack stack) {
        stack.remove(TYPE);
    }

    /** Every marked stack within the player's reach once, with what tells its holder that it changed. */
    static void visit(ServerPlayer player, BiConsumer<ItemStack, Runnable> visitor) {
        Set<ItemStack> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        BiConsumer<ItemStack, Runnable> each = (stack, changed) -> {
            if (of(stack) != 0 && seen.add(stack)) visitor.accept(stack, changed);
        };
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            each.accept(inventory.getItem(slot), inventory::setChanged);
        }
        for (var menu : List.of(player.inventoryMenu, player.containerMenu)) {
            each.accept(menu.getCarried(), () -> {});
            menu.slots.forEach(slot -> each.accept(slot.getItem(), slot::setChanged));
        }
        WornPiece.curios(player).forEach(stack -> each.accept(stack, () -> {}));
        for (var item : player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(DROPPED_WITHIN_BLOCKS))) {
            // The entity sends its stack only when it is given another object.
            each.accept(item.getItem(), () -> item.setItem(item.getItem().copy()));
        }
    }
}
