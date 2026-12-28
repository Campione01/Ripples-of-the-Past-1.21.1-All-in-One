package rotp.addons.twoh.overwrite.conversion.body;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.FluidInteractionRegistry.InteractionInformation;
import net.neoforged.neoforge.fluids.FluidType;
import rotp.addons.twoh.overwrite.conversion.body.mixin.FireInvoker;
import rotp.addons.twoh.overwrite.conversion.body.mixin.FlowingFluidInvoker;
import rotp.addons.twoh.overwrite.conversion.body.mixin.FluidInteractionsAccessor;

/**
 * What water, lava, rain and fire of the world do to a walking block. Every rule is the game's; only the place at which it is
 * asked is the being's. A walking fire neither spreads nor burns down by itself, and a walking fluid does not flow. Server side.
 */
final class BodyElements {
    // FireBlock.tick: how often a fire looks around, and out of how many times it sets its neighbours alight.
    private static final int FIRE_LOOKS_EVERY_TICKS = 30;
    private static final int FIRE_LOOKS_LATER_TICKS = 10;
    private static final int CATCHES_BESIDE = 300;
    private static final int CATCHES_ABOVE_OR_BELOW = 250;
    private static final float RAIN_PUTS_OUT = 0.2F;

    private BodyElements() {}

    static void feel(WalkingBody body, ServerLevel level) {
        BlockPos cell = body.cell();
        if (!level.isLoaded(cell)) return;
        if (body.block().getBlock() instanceof LiquidBlock) mix(body, level, cell);
        else if (isWashedAway(body, level, cell)) return;
        else if (touchesFluid(level, cell)) harden(body, level, cell);
        if (!body.isThere() || --body.ticksToNextFire > 0) return;
        body.ticksToNextFire = FIRE_LOOKS_EVERY_TICKS + level.random.nextInt(FIRE_LOOKS_LATER_TICKS);
        if (!level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK)) return;
        if (body.block().getBlock() instanceof FireBlock fire) {
            if (level.isRaining() && ((FireInvoker) fire).twoh$isNearRain(level, cell) && level.random.nextFloat() < RAIN_PUTS_OUT) {
                BodyCell.perish(body, cell, () -> level.removeBlock(cell, false));
            }
        }
        else catchFire(body, level, cell);
    }

    /** Lava that comes beside water is stone. */
    private static void mix(WalkingBody body, ServerLevel level, BlockPos cell) {
        FluidState fluid = body.block().getFluidState();
        Map<FluidType, List<InteractionInformation>> interactions = FluidInteractionsAccessor.twoh$interactions();
        for (InteractionInformation interaction : interactions.getOrDefault(fluid.getFluidType(), List.of())) {
            for (Direction direction : Direction.values()) {
                // What is below a fluid does nothing to it, but it can have walked into something.
                BlockPos beside = direction == Direction.DOWN ? cell : cell.relative(direction);
                if (!interaction.predicate().test(level, cell, beside, fluid)) continue;
                BodyCell.act(body, cell, (Entity) null, () -> interaction.interaction().interact(level, cell, beside, fluid));
                return;
            }
        }
    }

    private static boolean isWashedAway(WalkingBody body, ServerLevel level, BlockPos cell) {
        FluidState fluid = level.getFluidState(cell);
        BlockState block = body.block();
        if (!(fluid.getType() instanceof FlowingFluid flowing) || block.getBlock() instanceof LiquidBlockContainer
                || !((FlowingFluidInvoker) flowing).twoh$canHoldFluid(level, cell, block, flowing)) return false;
        Runnable washing = () -> {
            ((FlowingFluidInvoker) flowing).twoh$beforeDestroyingBlock(level, cell, block);
            level.removeBlock(cell, false);
        };
        if (fluid.is(FluidTags.WATER)) BodyCell.perish(body, cell, washing);
        else BodyCell.act(body, cell, (Entity) null, washing);
        return true;
    }

    private static boolean touchesFluid(ServerLevel level, BlockPos cell) {
        for (Direction direction : Direction.values()) {
            if (!level.getFluidState(cell.relative(direction)).isEmpty()) return true;
        }
        return !level.getFluidState(cell).isEmpty();
    }

    /** What a block becomes by a fluid beside it, as concrete powder does. One that only loses its hold there keeps it here. */
    private static void harden(WalkingBody body, ServerLevel level, BlockPos cell) {
        BlockState next = Block.updateFromNeighbourShapes(body.block(), level, cell);
        if (next.isAir() || next.is(body.block().getBlock())) return;
        BodyCell.act(body, cell, (Entity) null, () -> level.setBlockAndUpdate(cell, next));
    }

    private static void catchFire(WalkingBody body, ServerLevel level, BlockPos cell) {
        RandomSource random = level.random;
        for (Direction direction : Direction.values()) {
            BlockState beside = level.getBlockState(cell.relative(direction));
            boolean inside = direction == Direction.DOWN && level.getBlockState(cell).getBlock() instanceof FireBlock;
            if (!inside && !(beside.getBlock() instanceof FireBlock)) continue;
            int chance = direction.getAxis() == Direction.Axis.Y ? CATCHES_ABOVE_OR_BELOW : CATCHES_BESIDE;
            if (random.nextInt(chance) >= body.block().getFlammability(level, cell, direction)) continue;
            BodyCell.act(body, cell, (Entity) null, () -> {
                body.block().onCaughtFire(level, cell, direction, null);
                level.removeBlock(cell, false);
            });
            return;
        }
    }
}
