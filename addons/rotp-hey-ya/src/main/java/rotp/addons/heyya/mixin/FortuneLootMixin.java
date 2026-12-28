package rotp.addons.heyya.mixin;

import java.util.function.Consumer;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.heyya.HeyYaFortune;

@Mixin(LootTable.class)
abstract class FortuneLootMixin {
    // Roll the original pools with the same advancing RNG. Global loot modifiers still run once.
    @WrapOperation(method = "getRandomItems(Lnet/minecraft/world/level/storage/loot/LootContext;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V"))
    private void heyYa$roll(LootTable table, LootContext context, Consumer<ItemStack> output, Operation<Void> original) {
        var rewards = HeyYaFortune.fieldRewards(table, context, output);
        int rolls = HeyYaFortune.rolls(table, context);
        for (int i = 0; i < rolls; ++i) original.call(table, context, rewards);
    }
}
