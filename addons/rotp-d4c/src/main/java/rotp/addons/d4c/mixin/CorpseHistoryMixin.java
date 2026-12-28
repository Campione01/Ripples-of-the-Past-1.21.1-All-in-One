package rotp.addons.d4c.mixin;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.d4c.D4CLoveTrainManga;
import rotp.core.subsystems.history.image.StandProofHistory;

@Mixin(value = StandProofHistory.class, remap = false)
abstract class CorpseHistoryMixin {
    @Inject(method = "turnBack(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/nbt/CompoundTag;"
            + "Lnet/minecraft/core/HolderLookup$Provider;Ljava/util/List;)V", at = @At("RETURN"))
    private static void d4c$keepLoan(CompoundTag back, CompoundTag now, HolderLookup.Provider registries,
            List<ItemStack> over, CallbackInfo callback) {
        D4CLoveTrainManga.keepLoan(back, now);
    }
}
