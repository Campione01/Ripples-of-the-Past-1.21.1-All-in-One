package rotp.addons.d4c.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.d4c.D4CCorpseStorage;

@Mixin(MinecartItem.class)
abstract class CorpseStorageMinecartItemMixin {
    @WrapOperation(method = "useOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean d4c$recordCartPlacement(ServerLevel level, Entity entity, Operation<Boolean> original, UseOnContext context) {
        boolean added = original.call(level, entity);
        if (added && context.getPlayer() instanceof ServerPlayer) {
            D4CCorpseStorage.cartPlaced(level, entity);
        }
        return added;
    }
}
