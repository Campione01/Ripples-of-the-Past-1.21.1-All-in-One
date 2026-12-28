package rotp.addons.sbrextras.explosives;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.addons.sbrextras.explosives.ExtrasComponents.Detonative;
import rotp.addons.sbrextras.explosives.ExtrasComponents.Detonator;

import static rotp.addons.sbrextras.explosives.ExtrasComponents.ITEM_DETONATIVE;
import static rotp.addons.sbrextras.explosives.ExtrasComponents.ITEM_DETONATOR;

final class DetonatorItem extends Item {
    DetonatorItem() {
        super(new Properties().stacksTo(1).component(ITEM_DETONATOR.get(), Detonator.IDLE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack remote = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack target = player.getItemInHand(other);
            Detonative charge = target.get(ITEM_DETONATIVE.get());
            Detonator state = remote.getOrDefault(ITEM_DETONATOR.get(), Detonator.IDLE);
            if (charge != null && player.isShiftKeyDown() == charge.uuid().isPresent()) {
                Optional<UUID> link = Optional.empty();
                if (!player.isShiftKeyDown()) {
                    link = Optional.of(state.uuid().orElseGet(UUID::randomUUID));
                    remote.set(ITEM_DETONATOR.get(), new Detonator(state.delay(), state.countDown(), link));
                    player.swing(other, true);
                }
                target.set(ITEM_DETONATIVE.get(), new Detonative(link, charge.explosionPower()));
            } else {
                level.playSound(null, player.blockPosition(), SoundEvents.STONE_BUTTON_CLICK_ON, player.getSoundSource(), 1, 1);
                remote.set(ITEM_DETONATOR.get(), new Detonator(state.delay(), state.delay(), state.uuid()));
            }
        }
        return InteractionResultHolder.sidedSuccess(remote, level.isClientSide());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (level.isClientSide()) return;
        Detonator state = stack.get(ITEM_DETONATOR.get());
        if (state == null || !state.active()) return;
        stack.set(ITEM_DETONATOR.get(), new Detonator(state.delay(), state.countDown() - 1, state.uuid()));
        if (state.countDown() == 0) {
            level.playSound(null, holder.blockPosition(), SoundEvents.STONE_BUTTON_CLICK_OFF, holder.getSoundSource(), 1, 1);
            state.uuid().ifPresent(id -> signal(holder, id));
        }
    }

    private static void signal(Entity holder, UUID id) {
        var range = holder.getBoundingBox().inflate(20);
        Level level = holder.level();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, range)) {
            trigger(holder, item, item.getItem(), id);
        }
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, range)) {
            if (living instanceof Player player) {
                var inventory = player.getInventory();
                for (int i = 0; i < inventory.getContainerSize(); ++i) {
                    trigger(holder, player, inventory.getItem(i), id);
                }
            } else {
                for (ItemStack stack : living.getAllSlots()) trigger(holder, living, stack, id);
            }
        }
    }

    private static void trigger(Entity holder, Entity target, ItemStack stack, UUID id) {
        Detonative charge = stack.get(ITEM_DETONATIVE.get());
        if (charge != null && charge.uuid().filter(id::equals).isPresent()) {
            ExtrasEvents.consumeCharge(target, stack, charge, holder);
        }
    }
}
