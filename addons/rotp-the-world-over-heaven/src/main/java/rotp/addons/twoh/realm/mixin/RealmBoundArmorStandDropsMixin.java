package rotp.addons.twoh.realm.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohSoulEnergy;

@Mixin(ArmorStand.class)
abstract class RealmBoundArmorStandDropsMixin {
    @WrapWithCondition(method = {"brokenByPlayer", "brokenByAnything"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V"))
    private boolean twoh$dropOnlyProtectedInRealm(Level level, BlockPos pos, ItemStack stack) {
        return TwohSoulEnergy.realmBinding((ArmorStand) (Object) this).isEmpty() || StandProof.protects(stack);
    }
}
