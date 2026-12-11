package rotp.addons.d4c.mixin;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.d4c.D4CCorpseRegistry;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.server.commands.ClearInventoryCommands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

@Mixin(ClearInventoryCommands.class)
public abstract class ClearInventoryCommandsMixin {
    @WrapOperation(method = "clearInventory", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/player/Inventory;clearOrCountMatchingItems"
                    + "(Ljava/util/function/Predicate;ILnet/minecraft/world/Container;)I"))
    private static int d4c$clearCorpse(Inventory inventory, Predicate<ItemStack> filter, int limit,
            Container crafting, Operation<Integer> original) {
        if (limit == 0 || !(inventory.player instanceof ServerPlayer player)
                || !D4CCorpseRegistry.enforced(player.server)) {
            return original.call(inventory, filter, limit, crafting);
        }

        // The vanilla predicate also visits slots after the limit is reached.
        // Release only a matched stack that vanilla actually emptied.
        Map<ItemStack, ItemStack> candidates = new IdentityHashMap<>();
        int cleared = original.call(inventory, (Predicate<ItemStack>) stack -> {
            if (!filter.test(stack)) {
                return false;
            }
            if (D4CSaintCorpse.isCorpse(stack) && stack.has(D4CSaintCorpse.TOKEN.get())) {
                candidates.putIfAbsent(stack, stack.copy());
            }
            return true;
        }, limit, crafting);
        for (var candidate : candidates.entrySet()) {
            if (candidate.getKey().isEmpty()) {
                D4CCorpseRegistry.get(player.server).cleared(candidate.getValue(), player);
            }
        }
        return cleared;
    }
}
