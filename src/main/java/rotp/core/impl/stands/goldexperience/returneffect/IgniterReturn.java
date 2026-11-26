package rotp.core.impl.stands.goldexperience.returneffect;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;

final class IgniterReturn {
    private IgniterReturn() {}

    @Nullable
    static ItemStack light(ReturnContext context, ItemStack stack) {
        BlockPos center = context.touched() && context.target() != null ? context.target().blockPosition() : context.pos();
        Direction heading = context.lifeform().getDirection();
        boolean lit = false;
        for (int offset = -1; offset <= 1; offset++) {
            lit |= lightOne(context, stack, center.relative(heading, offset), heading);
        }
        if (!lit) {
            return null;
        }
        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(1, context.level(), context.lifeform(), item -> {});
            return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean lightOne(ReturnContext context, ItemStack stack, BlockPos pos, Direction heading) {
        if (!context.canInteract(pos, stack)) {
            return false;
        }
        var level = context.level();
        BlockState before = level.getBlockState(pos);
        BlockState after;
        if (before.getBlock() instanceof TntBlock) {
            after = Blocks.AIR.defaultBlockState();
        } else {
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
            var use = new UseOnContext(level, context.creator(), InteractionHand.MAIN_HAND, stack, hit) {
                @Override
                public Direction getHorizontalDirection() {
                    return heading;
                }
            };
            after = before.getToolModifiedState(use, ItemAbilities.FIRESTARTER_LIGHT, false);
            if (after == null && BaseFireBlock.canBePlacedAt(level, pos, heading)) {
                after = BaseFireBlock.getState(level, pos);
            }
        }
        BlockState next = after;
        if (next == null || !context.place(pos, stack, () -> level.setBlock(pos, next, Block.UPDATE_ALL_IMMEDIATE))) {
            return false;
        }
        if (before.getBlock() instanceof TntBlock tnt) {
            tnt.onCaughtFire(before, level, pos, Direction.UP, context.creator());
        }
        var sound = stack.getItem() instanceof FireChargeItem ? SoundEvents.FIRECHARGE_USE : SoundEvents.FLINTANDSTEEL_USE;
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0F, 0.8F + level.random.nextFloat() * 0.4F);
        level.gameEvent(context.creator(), before.isAir() ? GameEvent.BLOCK_PLACE : GameEvent.BLOCK_CHANGE, pos);
        return true;
    }
}
