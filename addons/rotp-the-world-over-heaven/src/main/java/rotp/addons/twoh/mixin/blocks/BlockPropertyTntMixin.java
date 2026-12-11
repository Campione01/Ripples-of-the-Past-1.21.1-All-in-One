package rotp.addons.twoh.mixin.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(TntBlock.class)
abstract class BlockPropertyTntMixin {
    @Inject(method = "onCaughtFire", at = @At("HEAD"), cancellable = true)
    private void twoh$preventPrime(BlockState state, Level level, BlockPos pos, @Nullable Direction side,
            @Nullable LivingEntity igniter, CallbackInfo ci) {
        if (protectedTnt(level, pos, state)) {
            ci.cancel();
        }
    }

    @Inject(method = "neighborChanged", at = @At("HEAD"), cancellable = true)
    private void twoh$preventPowerPrime(BlockState state, Level level, BlockPos pos, Block neighbor,
            BlockPos fromPos, boolean moved, CallbackInfo ci) {
        if (protectedTnt(level, pos, state)) {
            ci.cancel();
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void twoh$preventItemPrime(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<ItemInteractionResult> cir) {
        if ((stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)) && protectedTnt(level, pos, state)) {
            cir.setReturnValue(ItemInteractionResult.FAIL);
        }
    }

    @Inject(method = "onProjectileHit", at = @At("HEAD"), cancellable = true)
    private void twoh$preventProjectilePrime(Level level, BlockState state, BlockHitResult hit,
            Projectile projectile, CallbackInfo ci) {
        if (projectile.isOnFire() && protectedTnt(level, hit.getBlockPos(), state)) {
            ci.cancel();
        }
    }

    private static boolean protectedTnt(Level level, BlockPos pos, BlockState state) {
        return BlockOverwrites.fireproof(level, pos, state) || BlockOverwrites.unbreakable(level, pos, state);
    }
}
