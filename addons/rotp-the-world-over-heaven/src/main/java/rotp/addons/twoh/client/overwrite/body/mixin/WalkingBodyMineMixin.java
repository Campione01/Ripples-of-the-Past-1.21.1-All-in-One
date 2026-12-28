package rotp.addons.twoh.client.overwrite.body.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.body.BodyDigging;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;

/** The keys of the player do with a walking block what they do with one of the world. */
@Mixin(Minecraft.class)
abstract class WalkingBodyMineMixin {
    @Shadow @Nullable public LocalPlayer player;

    @WrapWithCondition(method = "startAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;"
            + "attack(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)V"))
    private boolean twoh$mineWalkingBlock(MultiPlayerGameMode mode, Player attacker, Entity target) {
        return !BodyDigging.start(target);
    }

    @Inject(method = "continueAttack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;stopDestroyBlock()V"))
    private void twoh$goOnWithWalkingBlock(boolean leftClick, CallbackInfo callback) {
        BodyDigging.goOn(leftClick);
    }

    @WrapOperation(method = "pickBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;"
            + "getPickedResult(Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack twoh$pickWalkingBlock(Entity entity, HitResult hit, Operation<ItemStack> original) {
        WalkingBody body = Walkers.bodyOf(entity);
        return body == null ? original.call(entity, hit) : body.block().getCloneItemStack(hit, entity.level(), body.cell(), player);
    }
}
