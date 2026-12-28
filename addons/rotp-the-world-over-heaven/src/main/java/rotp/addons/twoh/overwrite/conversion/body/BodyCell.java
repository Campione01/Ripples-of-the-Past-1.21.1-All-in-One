package rotp.addons.twoh.overwrite.conversion.body;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.conversion.ConversionWalkers;
import rotp.core.util.functions.DamageUtil;

/**
 * The place at which a walking block does something. The game's code of that block writes to its own cell, breaking and changing
 * itself there; as long as this is open such a write goes to the being, and the world's cell is left alone.
 */
public final class BodyCell {
    private final WalkingBody body;
    private final BlockPos pos;
    private final DamageSource doing;
    /** What the block is after the deed; null while it is still itself. */
    @Nullable private BlockState next;

    private BodyCell(WalkingBody body, BlockPos pos, DamageSource doing) {
        this.body = body;
        this.pos = pos.immutable();
        this.doing = doing;
    }

    /**
     * Lets the block of this body do something. What became of it by that happens to the being afterwards.
     *
     * @param pos the cell that this block takes for its own
     * @param by  whose doing it is, or null
     */
    static void act(WalkingBody body, BlockPos pos, @Nullable Entity by, Runnable deed) {
        act(body, pos, source(body, by), deed);
    }

    static void act(WalkingBody body, BlockPos pos, DamageSource doing, Runnable deed) {
        act(body, pos, doing, false, deed);
    }

    /** The same with nobody behind it, where the end that this may put to the block lies in what the block is, as when rain falls on fire. */
    static void perish(WalkingBody body, BlockPos pos, Runnable end) {
        act(body, pos, source(body, null), true, end);
    }

    private static DamageSource source(WalkingBody body, @Nullable Entity by) {
        return new DamageSource(DamageUtil.type(body.being.level(), DamageTypes.GENERIC), by);
    }

    private static void act(WalkingBody body, BlockPos pos, DamageSource doing, boolean byItself, Runnable deed) {
        Walkers walkers = Walkers.of(body.being.level());
        BodyCell outer = walkers.acting;
        BodyCell here = new BodyCell(body, pos, doing);
        walkers.acting = here;
        try {
            deed.run();
        }
        finally {
            walkers.acting = outer;
        }
        if (here.next != null) ConversionWalkers.turnedInto(body.being, here.next, doing, byItself);
    }

    /** The one whose block writes to this cell right now, or null. */
    @Nullable
    public static BodyCell writing(Level level, BlockPos pos) {
        BodyCell cell = Walkers.of(level).acting;
        return cell != null && cell.pos.equals(pos) ? cell : null;
    }

    /** The being whose block it is. */
    public LivingEntity being() {
        return body.being();
    }

    /**
     * The block wants to be this from now on.
     *
     * @return whether it is, or will be when the deed is done. A client waits for its server
     */
    public boolean set(BlockState state) {
        if (body.being.level().isClientSide || next != null) return false;
        // How it stands and how full it is only counts in a cell of the world.
        if (!state.is(body.block().getBlock())) next = state;
        return true;
    }

    /** @param breaker whom the block's code names, or null */
    public boolean destroy(boolean drops, @Nullable Entity breaker) {
        Level level = body.being.level();
        if (level.isClientSide || next != null) return false;
        if (drops) {
            Entity by = breaker != null ? breaker : doing.getEntity();
            body.parts().forEach(part -> Block.dropResources(part.state(), level, pos, null, by, ItemStack.EMPTY));
        }
        next = Blocks.AIR.defaultBlockState();
        return true;
    }
}
