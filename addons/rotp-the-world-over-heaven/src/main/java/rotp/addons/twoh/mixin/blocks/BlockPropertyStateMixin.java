package rotp.addons.twoh.mixin.blocks;

import java.util.function.BiConsumer;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockPropertyStateMixin {
    @Inject(method = {"tick", "randomTick"}, at = @At("HEAD"), cancellable = true)
    private void twoh$holdTick(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleNeighborChanged", at = @At("HEAD"), cancellable = true)
    private void twoh$holdNeighborChange(Level level, BlockPos pos, Block block, BlockPos fromPos,
            boolean isMoving, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void twoh$holdShape(Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos fromPos,
            CallbackInfoReturnable<BlockState> cir) {
        BlockState state = (BlockState) (Object) this;
        if (BlockOverwrites.stasis(level, pos, state)) {
            cir.setReturnValue(state);
        }
    }

    @WrapMethod(method = "useItemOn")
    private ItemInteractionResult twoh$useItemByHand(ItemStack stack, Level level, Player player, InteractionHand hand,
            BlockHitResult hit, Operation<ItemInteractionResult> original) {
        return BlockOverwrites.byHand(player, () -> original.call(stack, level, player, hand, hit));
    }

    @WrapMethod(method = "useWithoutItem")
    private InteractionResult twoh$useByHand(Level level, Player player, BlockHitResult hit, Operation<InteractionResult> original) {
        return BlockOverwrites.byHand(player, () -> original.call(level, player, hit));
    }

    @WrapMethod(method = "onExplosionHit")
    private void twoh$dropOwnContents(Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops,
            Operation<Void> original) {
        BlockOverwrites.withOwnContents(level, pos, (BlockState) (Object) this, () -> original.call(level, pos, explosion, drops));
    }

    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void twoh$holdEntityTrigger(Level level, BlockPos pos, Entity entity, CallbackInfo ci) {
        if (BlockOverwrites.stasis(level, pos, (BlockState) (Object) this)) {
            ci.cancel();
        }
    }
}
