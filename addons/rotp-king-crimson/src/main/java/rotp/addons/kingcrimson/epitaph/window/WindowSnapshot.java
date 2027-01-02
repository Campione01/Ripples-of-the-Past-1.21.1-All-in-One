package rotp.addons.kingcrimson.epitaph.window;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.kingcrimson.mixin.epitaph.CooldownInstanceAccessor;
import rotp.addons.kingcrimson.mixin.epitaph.ItemCooldownsAccessor;
import rotp.addons.kingcrimson.mixin.epitaph.LivingStateAccessor;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.StandHands;
import rotp.core.core.EventHandler;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.image.StandProofHistory;

/**
 * A participant of a window as he was at the press (EPITAPH-ARCH 3.5). His saved data whole, attachments and the data of
 * other mods with it, taken and put back by the helper of the core, which keeps the Stand he has out; and what saved
 * data does not hold: what he rides, how far his arm has swung back, for a player the stack on his cursor, the crafting
 * grid of his inventory and his item cooldowns, and for a Stand what it holds.
 */
public final class WindowSnapshot {
    /** The places of a player that saved data does not hold: the cursor, and from the next on the crafting grid. */
    private static final int CURSOR = 0;
    private static final int GRID = 1;

    private final EntityStateRestore.Snapshot state;
    @Nullable
    private final Entity vehicle;
    private final int attackStrengthTicker;
    private final SortedMap<Integer, ItemStack> loose;
    private final Map<Item, Integer> itemCooldowns = new HashMap<>();
    private final StandHands hands;

    private WindowSnapshot(Entity entity) {
        state = EntityStateRestore.capture(entity);
        vehicle = entity.getVehicle();
        attackStrengthTicker = entity instanceof LivingEntity living
                ? ((LivingStateAccessor) living).kingCrimson$attackStrengthTicker() : 0;
        hands = entity instanceof StandEntity stand ? StandHands.of(stand) : StandHands.EMPTY;
        if (entity instanceof ServerPlayer player) {
            loose = looseOf(player);
            cooldownsOf(player, itemCooldowns);
        } else {
            loose = new TreeMap<>();
        }
    }

    public static WindowSnapshot of(Entity entity) {
        return new WindowSnapshot(entity);
    }

    /** To make the participant again; the entity is the one the snapshot was taken of. */
    EntityCopy copyOf(Entity entity) {
        return EntityCopy.of(state.tag(), entity);
    }

    boolean noPhysics() {
        return state.noPhysics();
    }

    /** What the participant rode, which may be gone by now. */
    @Nullable
    Entity vehicle() {
        return vehicle;
    }

    /** What the participant holds as a Stand. */
    StandHands hands() {
        return hands;
    }

    private static SortedMap<Integer, ItemStack> looseOf(ServerPlayer player) {
        SortedMap<Integer, ItemStack> stacks = new TreeMap<>();
        stacks.put(CURSOR, player.inventoryMenu.getCarried().copy());
        CraftingContainer craft = player.inventoryMenu.getCraftSlots();
        for (int slot = 0; slot < craft.getContainerSize(); slot++) {
            stacks.put(GRID + slot, craft.getItem(slot).copy());
        }
        stacks.values().removeIf(ItemStack::isEmpty);
        return stacks;
    }

    /** The item cooldowns of a player, put into the map: for each item, the ticks it still has to wait. */
    public static void cooldownsOf(ServerPlayer player, Map<Item, Integer> left) {
        ItemCooldownsAccessor waits = (ItemCooldownsAccessor) player.getCooldowns();
        for (Map.Entry<Item, Object> entry : waits.kingCrimson$cooldowns().entrySet()) {
            int ticks = ((CooldownInstanceAccessor) entry.getValue()).kingCrimson$endTime() - waits.kingCrimson$tickCount();
            if (ticks > 0) {
                left.put(entry.getKey(), ticks);
            }
        }
    }

    /**
     * Puts the participant back as he was at the press, on the live entity: it stays in its level, with the Stand it has out.
     * Not what he rode, nor what he holds as a Stand.
     *
     * @return the items that have no place with him any more
     */
    List<ItemStack> restore(Entity entity, ProofItems proofItems) {
        // A body burnt open by its own Hamon is whole again, as after any rewind: a burst would kill him all the same. Before
        // his data comes back, for the stun of a burst goes with it, and he may have had another at the press.
        if (entity instanceof LivingEntity living && SunburstState.isBurntOpen(living)) {
            SunburstState.get(living).clear();
        }
        List<ItemStack> over = new ArrayList<>(EntityStateRestore.restore(entity, state, proofItems));
        if (entity instanceof LivingEntity living) {
            ((LivingStateAccessor) living).kingCrimson$setAttackStrengthTicker(attackStrengthTicker);
            // What he began to draw, eat or block with in the window is not carried on: his phantom did none of it.
            living.stopUsingItem();
        }
        if (entity instanceof ServerPlayer player) {
            restoreLoose(player, proofItems, over);
            restoreCooldowns(player.getCooldowns(), player);
            // His own client needs what a watcher learns before it gets the powers only he may see.
            if (!(player instanceof FakePlayer) && player.connection != null) {
                EventHooks.onStartEntityTracking(player, player);
            }
            EventHandler.syncAttachedData(player);
            player.inventoryMenu.broadcastFullState();
        }
        if (entity instanceof LivingEntity) {
            ServerLevel level = (ServerLevel) entity.level();
            for (ServerPlayer watcher : level.getChunkSource().chunkMap.getPlayersWatching(entity)) {
                EventHooks.onStartEntityTracking(entity, watcher);
            }
        }
        return over;
    }

    private void restoreLoose(ServerPlayer player, ProofItems proofItems, List<ItemStack> over) {
        SortedMap<Integer, ItemStack> stacks = new TreeMap<>();
        loose.forEach((place, stack) -> stacks.put(place, stack.copy()));
        CraftingContainer craft = player.inventoryMenu.getCraftSlots();
        if (proofItems == ProofItems.STAY) {
            StandProofHistory.turnBack(stacks, looseOf(player), IntStream.range(CURSOR, GRID + craft.getContainerSize()),
                    player.registryAccess(), over);
        }
        player.inventoryMenu.setCarried(stacks.getOrDefault(CURSOR, ItemStack.EMPTY));
        for (int slot = 0; slot < craft.getContainerSize(); slot++) {
            craft.setItem(slot, stacks.getOrDefault(GRID + slot, ItemStack.EMPTY));
        }
    }

    private void restoreCooldowns(ItemCooldowns waits, ServerPlayer player) {
        Map<Item, Integer> now = new HashMap<>();
        cooldownsOf(player, now);
        for (Item item : now.keySet()) {
            if (!itemCooldowns.containsKey(item)) {
                waits.removeCooldown(item);
            }
        }
        for (Map.Entry<Item, Integer> wait : itemCooldowns.entrySet()) {
            if (!wait.getValue().equals(now.get(wait.getKey()))) {
                waits.addCooldown(wait.getKey(), wait.getValue());
            }
        }
    }
}
