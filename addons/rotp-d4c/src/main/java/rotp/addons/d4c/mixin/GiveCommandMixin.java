package rotp.addons.d4c.mixin;

import java.util.Collection;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.commands.GiveCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

@Mixin(GiveCommand.class)
public abstract class GiveCommandMixin {
    @Inject(method = "giveItem", at = @At("HEAD"), cancellable = true)
    private static void d4c$giveCorpse(CommandSourceStack source, ItemInput input, Collection<ServerPlayer> targets,
            int count, CallbackInfoReturnable<Integer> callback) throws CommandSyntaxException {
        if (!D4CCorpseRegistry.enforced(source.getServer())
                || !D4CSaintCorpse.isCorpse(input.getItem())) {
            return;
        }

        if (D4CSaintCorpse.isEyeBundle(input.getItem())) {
            source.sendFailure(Component.translatable("d4c.saint_corpse.issue.give_bundle"));
            callback.setReturnValue(0);
            return;
        }

        ItemStack template = input.createItemStack(1, false);
        long limit = (long) template.getMaxStackSize() * GiveCommand.MAX_ALLOWED_ITEMSTACKS;
        if (count > limit) {
            source.sendFailure(Component.translatable("commands.give.failed.toomanyitems", limit,
                    template.getDisplayName()));
            callback.setReturnValue(0);
            return;
        }
        long requested = (long) count * targets.size();
        if (template.has(D4CSaintCorpse.TOKEN.get()) || template.has(D4CSaintCorpse.SEALED_STAND.get())) {
            source.sendFailure(Component.translatable("d4c.saint_corpse.issue.give_result",
                    template.getDisplayName(), 0, requested).append(" ")
                    .append(Component.translatable("d4c.saint_corpse.issue.give_invalid")));
            callback.setReturnValue(0);
            return;
        }

        D4CCorpseRegistry registry = D4CCorpseRegistry.get(source.getServer());
        int accepted = 0;
        long unavailable = 0;
        long failed = 0;
        for (ServerPlayer player : targets) {
            for (int i = 0; i < count; i++) {
                ItemStack stack = template.copy();
                if (!registry.allocateForIssue(stack, true, player)) {
                    unavailable++;
                }
                else if (d4c$deliverCorpse(stack, player, registry)) {
                    accepted++;
                }
                else {
                    failed++;
                }
            }
        }

        MutableComponent result = Component.translatable("d4c.saint_corpse.issue.give_result",
                template.getDisplayName(), accepted, requested);
        if (unavailable != 0) {
            result.append(" ").append(Component.translatable("d4c.saint_corpse.issue.give_unavailable", unavailable));
        }
        if (failed != 0) {
            result.append(" ").append(Component.translatable("d4c.saint_corpse.issue.give_delivery_failed", failed));
        }
        if (accepted == 0) {
            source.sendFailure(result);
        }
        else {
            source.sendSuccess(() -> result, true);
        }
        callback.setReturnValue(accepted);
    }

    @Unique
    private static boolean d4c$deliverCorpse(ItemStack stack, ServerPlayer player, D4CCorpseRegistry registry) {
        Inventory inventory = player.getInventory();
        ItemStack issued = stack.copy();
        // Inventory.add consumes overflow for players with infinite materials. Find a place for the part first.
        int slot = inventory.getFreeSlot();
        if (slot >= 0 && inventory.add(slot, stack) && stack.isEmpty()) {
            D4CCorpseEvents.reconcileGivenCorpse(player);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.PLAYERS, 0.2F,
                    ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F);
            // The fake pickup entity would enter the registry before vanilla flags it as fake.
            player.containerMenu.broadcastChanges();
            return true;
        }

        ItemEntity dropped = stack.isEmpty() ? null : player.drop(stack, false);
        if (dropped != null && player.serverLevel().getEntity(dropped.getUUID()) == dropped
                && dropped.getItem().is(issued.getItem()) && dropped.getItem().getCount() == 1
                && issued.get(D4CSaintCorpse.TOKEN.get()).equals(dropped.getItem().get(D4CSaintCorpse.TOKEN.get()))) {
            dropped.setNoPickUpDelay();
            dropped.setTarget(player.getUUID());
            return true;
        }
        registry.cancelIssue(issued, player);
        return false;
    }
}
