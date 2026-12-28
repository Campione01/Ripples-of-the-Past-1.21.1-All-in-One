package rotp.addons.sbrextras.guns;

import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.item.TommyGunItem;

final class GunReload {
    private GunReload() {}

    static void sound(Player player, Supplier<SoundEvent> cue) {
        if (cue != null) {
            player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                    cue.get(), player.getSoundSource(), 1, 1);
        }
    }

    static int duration(GunItem gun, ItemStack stack, Level level) {
        int normal = gun.kind().timing.ticks(gun.capacity() - gun.ammo(stack));
        return gun.kind() == GunKind.WINCHESTER && GunEnchantments.has(stack, level, GunEnchantments.FAST_RELOAD)
                ? Math.round(normal * .8F) : normal;
    }

    static boolean start(GunItem gun, ItemStack stack, Player player) {
        if (GunItem.busy(player)) {
            return false;
        }
        if (gun.ammo(stack) == gun.capacity()) {
            if (!player.level().isClientSide()) {
                player.displayClientMessage(Component.translatable("item.rotp_sbr_extras.gun.reload_full"), true);
            }
            return false;
        }
        if (!canPay(gun, stack, player)) {
            if (!player.level().isClientSide()) {
                var materials = Component.empty();
                for (var cost : gun.kind().cost) {
                    if (!materials.getSiblings().isEmpty()) {
                        materials.append(", ");
                    }
                    materials.append(needed(gun, stack, cost) + " ").append(cost.item().getDescription());
                }
                player.displayClientMessage(Component.translatable("item.rotp_sbr_extras.gun.reload_missing", materials), true);
            }
            return false;
        }
        Level level = player.level();
        if (!level.isClientSide()) {
            stack.set(GunItems.GUN_STATE.get(), GunState.of(stack).reload(level.getGameTime(), duration(gun, stack, level),
                    player.getUUID()));
            sound(player, gun.kind().sounds.start());
        }
        return true;
    }

    private static int needed(GunItem gun, ItemStack stack, GunKind.Cost cost) {
        return Math.ceilDiv(cost.full() * (gun.capacity() - gun.ammo(stack)), gun.capacity());
    }

    private static int materials(Player player, GunKind.Cost cost, int consume) {
        return player.getInventory().clearOrCountMatchingItems(s -> s.is(cost.item()), consume,
                player.inventoryMenu.getCraftSlots());
    }

    private static boolean canPay(GunItem gun, ItemStack stack, Player player) {
        if (player.getAbilities().instabuild) {
            return true;
        }
        for (var cost : gun.kind().cost) {
            if (materials(player, cost, 0) < needed(gun, stack, cost)) {
                return false;
            }
        }
        return true;
    }

    /** Puts a reload back to its start while its hand cannot act, so that it begins anew afterwards. */
    private static boolean hold(GunItem gun, ItemStack stack, Player player, InteractionHand hand) {
        if (LivingHandUseBlockers.canUseHand(player, hand)) {
            return false;
        }
        Level level = player.level();
        stack.set(GunItems.GUN_STATE.get(), GunState.of(stack).reload(level.getGameTime(), duration(gun, stack, level)));
        return true;
    }

    // The inventory of a player stopped in time, or whose own clock stands, does not tick.
    static void holdInStop(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (Player player : level.players()) {
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = player.getItemInHand(hand);
                if (stack.getItem() instanceof GunItem gun && GunState.of(stack).reloading()) {
                    hold(gun, stack, player, hand);
                }
            }
        }
    }

    static void tick(GunItem gun, ItemStack stack, Player player, GunState state) {
        // A gun dropped or stored mid-reload and taken by another player stops; he is not charged for it.
        boolean held = (player.getMainHandItem() == stack || player.getOffhandItem() == stack)
                && state.reloader().map(player.getUUID()::equals).orElse(true);
        if (held && hold(gun, stack, player,
                player.getMainHandItem() == stack ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND)) {
            return;
        }
        int remaining = held ? state.reloadTicks() - 1 : 0;
        stack.set(GunItems.GUN_STATE.get(), state.reload(state.reloadStartTick(), remaining));
        if (!held) {
            return;
        }
        GunKind kind = gun.kind();
        int rounds = gun.capacity() - gun.ammo(stack);
        int total = duration(gun, stack, player.level());
        int elapsed = total - remaining;
        float rate = 20F * total / kind.timing.ticks(rounds);
        for (int i = 0; i < rounds; i++) {
            if (elapsed == Math.round((kind.timing.intro() + i * kind.timing.round() + .1F) * rate)) {
                sound(player, kind.sounds.round());
            }
        }
        if (elapsed == Math.round((kind.timing.intro() + rounds * kind.timing.round()) * rate)) {
            sound(player, kind.sounds.close());
        }
        if (remaining == 0 && canPay(gun, stack, player)) {
            if (!player.getAbilities().instabuild) {
                for (var cost : kind.cost) {
                    materials(player, cost, needed(gun, stack, cost));
                }
            }
            TommyGunItem.setAmmo(stack, gun.capacity());
            GunAdjustments.reloaded(stack);
        }
    }
}
