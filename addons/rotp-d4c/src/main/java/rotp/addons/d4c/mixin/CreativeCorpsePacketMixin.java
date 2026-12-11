package rotp.addons.d4c.mixin;

import java.util.UUID;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CreativeCorpsePacketMixin {
    @Shadow public ServerPlayer player;

    @Unique private Slot d4c$pickedSource;
    @Unique private ItemStack d4c$pickedStock = ItemStack.EMPTY;
    @Unique private Slot d4c$pendingSource;
    @Unique private ServerboundSetCreativeModeSlotPacket d4c$pendingDestination;
    @Unique private int d4c$pendingTick;

    @WrapOperation(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/inventory/Slot;setByPlayer(Lnet/minecraft/world/item/ItemStack;)V"))
    private void d4c$setCreativeSlot(Slot destination, ItemStack submitted, Operation<Void> original) {
        if (!D4CCorpseRegistry.enforced(player.server)) {
            d4c$clearPending();
            d4c$clearPicked();
            original.call(destination, submitted);
            return;
        }
        ItemStack existing = destination.getItem();
        if (!D4CSaintCorpse.isCorpse(existing) && !D4CSaintCorpse.isCorpse(submitted)) {
            d4c$clearPending();
            original.call(destination, submitted);
            return;
        }
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        if (D4CSaintCorpse.isCorpse(existing)) {
            if (submitted.isEmpty()) {
                d4c$takeCreativeStock(destination, existing, registry);
            }
            else if (ItemStack.matches(submitted, existing)) {
                if (d4c$pickedSource == destination) {
                    d4c$clearPicked();
                }
            }
            else {
                d4c$denyCreative(destination);
            }
            return;
        }
        d4c$clearPending();
        if (submitted.getCount() == 1 && destination.container == player.getInventory()) {
            ItemStack carried = d4c$takeCreativeCursor(submitted, registry);
            if (!carried.isEmpty()) {
                original.call(destination, carried);
                return;
            }
            Slot source = d4c$matchingPickedSource(submitted, registry);
            if (source != null) {
                ItemStack stock = source.getItem();
                source.setByPlayer(ItemStack.EMPTY);
                d4c$clearPicked();
                original.call(destination, stock);
                return;
            }
            if (submitted.has(D4CSaintCorpse.TOKEN.get())) {
                if (existing.isEmpty() && d4c$stageDestination(destination.index, submitted, registry)) {
                    return;
                }
            }
            else if (registry.allocateForIssue(submitted, true, player)) {
                ItemStack issued = submitted.copy();
                original.call(destination, submitted);
                if (!d4c$isSameCorpse(issued, destination.getItem())) {
                    registry.cancelIssue(issued, player);
                    d4c$denyCreative(destination);
                }
                else {
                    D4CCorpseEvents.reconcileGivenCorpse(player);
                }
                return;
            }
        }
        d4c$denyCreative(destination);
    }

    @WrapOperation(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/level/ServerPlayer;drop"
                    + "(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity d4c$dropCreativeStock(ServerPlayer target, ItemStack submitted, boolean trace,
            Operation<ItemEntity> original, ServerboundSetCreativeModeSlotPacket packet) {
        d4c$clearPending();
        if (!D4CCorpseRegistry.enforced(player.server)) {
            d4c$clearPicked();
            return original.call(target, submitted, trace);
        }
        if (!D4CSaintCorpse.isCorpse(submitted)) {
            return original.call(target, submitted, trace);
        }
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        if (packet.slotNum() == -1 && submitted.getCount() == 1) {
            ItemStack carried = d4c$takeCreativeCursor(submitted, registry);
            if (!carried.isEmpty()) {
                ItemStack stock = carried.copy();
                ItemEntity entity = original.call(target, carried, trace);
                if (!d4c$landed(entity, stock)) {
                    player.inventoryMenu.setCarried(stock);
                    d4c$denyCreative(null);
                }
                return entity;
            }
            Slot source = d4c$matchingPickedSource(submitted, registry);
            if (source != null) {
                return d4c$dropFromSource(source, trace);
            }
            if (submitted.has(D4CSaintCorpse.TOKEN.get())) {
                if (d4c$stageDestination(-1, submitted, registry)) {
                    return null;
                }
            }
            else if (registry.allocateForIssue(submitted, true, player)) {
                ItemStack issued = submitted.copy();
                ItemEntity entity = original.call(target, submitted, trace);
                if (!d4c$landed(entity, issued)) {
                    registry.cancelIssue(issued, player);
                    d4c$denyCreative(null);
                }
                return entity;
            }
        }
        d4c$denyCreative(null);
        return null;
    }

    @Unique
    private void d4c$takeCreativeStock(Slot source, ItemStack stock, D4CCorpseRegistry registry) {
        ServerboundSetCreativeModeSlotPacket pending = d4c$pendingDestination;
        boolean confirmed = pending != null && d4c$pendingSource == source && player.tickCount - d4c$pendingTick <= 2
                && d4c$matchesStock(pending.itemStack(), stock, registry);
        d4c$clearPending();
        if (confirmed) {
            if (pending.slotNum() == -1) {
                d4c$dropFromSource(source, true);
                return;
            }
            Slot destination = player.inventoryMenu.getSlot(pending.slotNum());
            if (!destination.hasItem()) {
                source.setByPlayer(ItemStack.EMPTY);
                d4c$clearPicked();
                destination.setByPlayer(stock);
                return;
            }
            d4c$denyCreative(destination);
        }
        if (d4c$matchesStock(stock, stock, registry)) {
            // The stock inventory tab sends an empty source before the client chooses the next slot.
            // Leave the genuine part in the authoritative inventory until both sides of the move arrive.
            d4c$pickedSource = source;
            d4c$pickedStock = stock;
        }
        else {
            d4c$denyCreative(source);
        }
    }

    @Unique
    private boolean d4c$stageDestination(int destination, ItemStack submitted, D4CCorpseRegistry registry) {
        if (player.containerMenu != player.inventoryMenu) {
            return false;
        }
        for (int index = 1; index <= 45; index++) {
            Slot source = player.inventoryMenu.getSlot(index);
            if (source.container == player.getInventory() && d4c$matchesStock(submitted, source.getItem(), registry)) {
                // The direct inventory-tab toss and some shift moves send the destination first.
                d4c$pendingSource = source;
                d4c$pendingDestination = new ServerboundSetCreativeModeSlotPacket(destination, submitted.copy());
                d4c$pendingTick = player.tickCount;
                return true;
            }
        }
        return false;
    }

    @Unique
    private Slot d4c$matchingPickedSource(ItemStack submitted, D4CCorpseRegistry registry) {
        if (d4c$pickedSource != null && d4c$pickedSource.getItem() == d4c$pickedStock
                && d4c$matchesStock(submitted, d4c$pickedStock, registry)) {
            return d4c$pickedSource;
        }
        return null;
    }

    @Unique
    private ItemStack d4c$takeCreativeCursor(ItemStack submitted, D4CCorpseRegistry registry) {
        ItemStack carried = player.inventoryMenu.getCarried();
        if (!d4c$matchesStock(submitted, carried, registry)) {
            return ItemStack.EMPTY;
        }
        player.inventoryMenu.setCarried(ItemStack.EMPTY);
        return carried;
    }

    @Unique
    private boolean d4c$matchesStock(ItemStack submitted, ItemStack actual, D4CCorpseRegistry registry) {
        return player.containerMenu == player.inventoryMenu && D4CSaintCorpse.isCorpse(actual)
                && ItemStack.matches(submitted, actual) && registry.mayKeepCreativeStack(submitted, actual, player);
    }

    @Unique
    private ItemEntity d4c$dropFromSource(Slot source, boolean trace) {
        ItemStack stock = source.getItem();
        ItemStack original = stock.copy();
        source.setByPlayer(ItemStack.EMPTY);
        d4c$clearPicked();
        ItemEntity entity = player.drop(stock, trace);
        if (!d4c$landed(entity, original)) {
            source.setByPlayer(original);
            d4c$denyCreative(source);
        }
        player.inventoryMenu.broadcastChanges();
        return entity;
    }

    @Unique
    private boolean d4c$landed(ItemEntity entity, ItemStack stock) {
        return entity != null && player.serverLevel().getEntity(entity.getUUID()) == entity
                && d4c$isSameCorpse(stock, entity.getItem());
    }

    @Unique
    private static boolean d4c$isSameCorpse(ItemStack expected, ItemStack actual) {
        UUID token = expected.get(D4CSaintCorpse.TOKEN.get());
        return token != null && actual.is(expected.getItem()) && actual.getCount() == 1
                && token.equals(actual.get(D4CSaintCorpse.TOKEN.get()));
    }

    @Unique
    private void d4c$clearPending() {
        d4c$pendingSource = null;
        d4c$pendingDestination = null;
    }

    @Unique
    private void d4c$clearPicked() {
        d4c$pickedSource = null;
        d4c$pickedStock = ItemStack.EMPTY;
    }

    @Unique
    private void d4c$denyCreative(Slot slot) {
        if (slot != null) {
            player.connection.send(new ClientboundContainerSetSlotPacket(player.inventoryMenu.containerId,
                    player.inventoryMenu.incrementStateId(), slot.index, slot.getItem()));
        }
        player.displayClientMessage(Component.translatable("d4c.saint_corpse.issue.creative_denied"), true);
    }
}
