package rotp.addons.scarymonsters.mixin;

import net.minecraft.advancements.critereon.PlayerInteractTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.scarymonsters.object.SourcePose;

@Mixin(PlayerInteractTrigger.class)
abstract class PosedSourceEntityUseMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("RETURN"))
    private void scaryMonsters$afterUsingSource(ServerPlayer player, ItemStack item, Entity entity, CallbackInfo callback) {
        SourcePose.usedEntity(entity, player);
    }
}
