package rotp.addons.bnrwk;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.bnrwk.BnrwkAbility.Move;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.input.AbilityInputState;
import rotp.core.client.input.InputHandler;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.objects_mc.ContainerSlotInput;

/** The sbraddon inventory action, using the same stored pins as a picked-up Item Bomb. */
final class InventoryItemBombAbility extends Ability {
    static final String ID = "bnrwk_inventory_item_bomb";
    private static final int MAX_PINS_PER_ITEM = 5;
    enum ArmResult { ARMED, FALLBACK, REFUSED }

    InventoryItemBombAbility(AbilityType<?> type, AbilityId id) {
        super(type, id);
        usageGroup = AbilityUsageGroup.INVENTORY;
        spriteName = Move.ITEM_BOMB.id;
        resolveLevelToUnlock(Move.ITEM_BOMB.resolve);
        cooldown(0, Move.ITEM_BOMB.cooldown, 0);
    }

    @Override
    public float getStaminaCost(Power<?> context) {
        return Move.ITEM_BOMB.stamina;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        return checkPerformerStun(context);
    }

    @Override
    public AbilityInputState cl_abilityInputState(Power<?> context) {
        AbilityInputState state = AbilityInputState.init();
        state.setFlag(AbilityInputState.ONLY_IN_CONTAINER, true);
        state.setFlag(AbilityInputState.IS_ACTIVE, !InputHandler.inputsDisabled
                && context.getUser() instanceof Player player && hoveredSlot(player) != null);
        return state;
    }

    /** The local player's own inventory slot with an item under the mouse in a container screen, else null. Client only. */
    @Nullable
    static ContainerSlotInput hoveredSlot(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player != player
                || !(mc.screen instanceof AbstractContainerScreen<?> screen)) {
            return null;
        }
        Slot hovered = screen.getSlotUnderMouse();
        return hovered != null && hovered.container == player.getInventory() && hovered.hasItem()
                ? ContainerSlotInput.cl_HoveredSlot() : null;
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf buffer, LivingEntity user, boolean isClientPlayer) {
        if (isClientPlayer && user instanceof Player player && player.level().isClientSide()) {
            ContainerSlotInput input = hoveredSlot(player);
            if (input != null) {
                // Creative inventory uses a client-only menu over the server's ordinary player slots.
                var menu = input.containerId() == player.inventoryMenu.containerId ? player.inventoryMenu : player.containerMenu;
                writeSelection(buffer, input, menu.getStateId());
            }
        }
    }

    static void writeSelection(FriendlyByteBuf buffer, ContainerSlotInput selection, int stateId) {
        ContainerSlotInput.STREAM_CODEC.encode(buffer, selection);
        buffer.writeVarInt(stateId);
    }

    @Nullable
    private static Slot selectedSlot(Player player, @Nullable ContainerSlotInput input) {
        if (input == null || input.slotNum() < 0 || input.slotNum() >= player.containerMenu.slots.size()) {
            return null;
        }
        Slot slot = input.getSlot(player);
        return slot != null && slot.container == player.getInventory() && slot.hasItem() && slot.mayPickup(player) ? slot : null;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
            float resolveTime, BufferingState state) {
        if (!(level instanceof ServerLevel server) || !(user instanceof Player player)
                || input == null || !input.isReadable()) {
            return null;
        }
        ContainerSlotInput selection = ContainerSlotInput.STREAM_CODEC.decode(input);
        Slot slot = selectedSlot(player, selection);
        if (input.readVarInt() != player.containerMenu.getStateId() || slot == null || BombUtil.isProtected(slot.getItem())) {
            refuse(player, ".select_item", "Select an item you can arm in your own inventory.");
            return null;
        }
        if (armOne(server, player, player, slot.getItem(), null, slot::set) != ArmResult.ARMED) return null;
        StandAbilityStamina.consume(this, StandPower.get(player), Move.ITEM_BOMB.stamina, false);
        server.playSound(null, player.blockPosition(), BnrwkAddon.PLANT.get(), player.getSoundSource(), 1.0F, 1.1F);
        state.setActionSuccess();
        return null;
    }

    ArmResult armHeld(ServerLevel server, LivingEntity owner, LivingEntity carrier, InteractionHand hand) {
        ItemStack held = carrier.getItemInHand(hand);
        if (held.isEmpty()) return ArmResult.REFUSED;
        if (BombUtil.isProtected(held)) return ArmResult.FALLBACK;
        // Asked before the stack is split: the rest would come as a gift, and only the armed one be turned away.
        if (PowerEffectImmunity.isImmune(carrier, owner, PowerEffectImmunity.Kind.INVENTORY)) return ArmResult.REFUSED;
        return armOne(server, owner, carrier, held, hand, armed -> carrier.setItemInHand(hand, armed));
    }

    private ArmResult armOne(ServerLevel server, LivingEntity owner, LivingEntity carrier, ItemStack source,
            @Nullable InteractionHand hand, Consumer<ItemStack> place) {
        ItemStack single = source.copyWithCount(1);
        ListTag pins = ArmedItems.getPins(single);
        if (pins == null) {
            pins = new ListTag();
        }
        if (pins.size() >= MAX_PINS_PER_ITEM) {
            refuse(owner, ".pin_cap", "This item already has five clock pins.");
            return ArmResult.REFUSED;
        }
        if (!storeRemainder(carrier, source, hand)) {
            if (hand != null) return ArmResult.FALLBACK;
            refuse(owner, ".no_room", "There is no room to separate one item.");
            return ArmResult.REFUSED;
        }
        ClockBombEntity pin = new ClockBombEntity(server);
        pin.setOwner(owner);
        pin.configure(BnrwkAbility.ITEM_DAMAGE, BnrwkAbility.ITEM_RADIUS * StandUserSize.moveSizeScale(owner),
                BnrwkAbility.FUSE_TICKS, false);
        pins.add(pin.writeStored());
        ArmedItems.setPins(single, pins);
        place.accept(single);
        if (carrier instanceof Player player) player.containerMenu.broadcastChanges();
        return ArmResult.ARMED;
    }

    private void refuse(LivingEntity player, String suffix, String fallback) {
        ConditionCheck.sendActionFailedMessage(this, ConditionCheck.createNegative(
                Component.translatableWithFallback(getTranslationKey(suffix), fallback)), player);
    }

    // Keep the armed item under the pointer. Never spill the remainder or partly merge a stack that will not fit.
    private static boolean storeRemainder(LivingEntity carrier, ItemStack source, @Nullable InteractionHand hand) {
        if (source.getCount() == 1) {
            return true;
        }
        ItemStack rest = source.copyWithCount(source.getCount() - 1);
        if (ArmedItems.isArmed(rest)) {
            ArmedItems.setPins(rest, null);
        }
        if (!(carrier instanceof Player player)) {
            InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack held = carrier.getItemInHand(other);
            if (!held.isEmpty()) {
                if (!ItemStack.isSameItemSameComponents(held, rest)
                        || held.getCount() + rest.getCount() > held.getMaxStackSize()) return false;
                rest.grow(held.getCount());
            }
            carrier.setItemInHand(other, rest);
            return true;
        }
        Inventory inventory = player.getInventory();
        int free = inventory.getFreeSlot();
        if (free >= 0) {
            inventory.setItem(free, rest);
            return true;
        }
        Map<Integer, ItemStack> merged = new LinkedHashMap<>();
        for (int i = 0; i < inventory.items.size(); i++) {
            ItemStack target = inventory.getItem(i);
            if (target == source || !ItemStack.isSameItemSameComponents(target, rest)) {
                continue;
            }
            int count = Math.min(rest.getCount(), inventory.getMaxStackSize(target) - target.getCount());
            if (count > 0) {
                merged.put(i, target.copyWithCount(target.getCount() + count));
                rest.shrink(count);
                if (rest.isEmpty()) {
                    merged.forEach(inventory::setItem);
                    return true;
                }
            }
        }
        return false;
    }
}
