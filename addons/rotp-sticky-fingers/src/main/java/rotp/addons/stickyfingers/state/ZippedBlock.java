package rotp.addons.stickyfingers.state;

import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.subsystems.history.apply.OpenMenus;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.util.mod.LogOnce;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What is in the block that a zipper takes the place of. All of it goes into the lease and comes out of it once: back
 * into the block, or to the ground. Server thread.
 */
final class ZippedBlock {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ClassValue<Boolean> REMOVED_AS_IN_THE_GAME = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return classWithOnRemove(type).getName().startsWith("net.minecraft.");
            }
            // a class of another mod that is not there; the loader throws a plain RuntimeException for a client class
            catch (NoSuchMethodException | LinkageError | RuntimeException unreadable) {
                LogOnce.warn(LOGGER, type.getName(),
                        "Cannot read what {} does as it is removed, so it takes no zipper", type.getName(), unreadable);
                return false;
            }
        }
    };

    private ZippedBlock() {
    }

    /**
     * Whether this kind of block is taken out of the world by the game's own rule. What a mod does as its block is
     * removed, breaking the other part of a piece of furniture for one, would not come back with the block.
     */
    static boolean isRemovedAsInTheGame(Class<? extends Block> type) {
        return REMOVED_AS_IN_THE_GAME.get(type);
    }

    private static Class<?> classWithOnRemove(Class<?> type) throws NoSuchMethodException {
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            try {
                declaring.getDeclaredMethod("onRemove",
                        BlockState.class, Level.class, BlockPos.class, BlockState.class, boolean.class);
                return declaring;
            }
            catch (NoSuchMethodException inherited) {
                // the class above has it
            }
        }
        throw new NoSuchMethodException(type.getName() + ".onRemove");
    }

    /** Whether that side of the block carries a zipper. What is in the block is asked by {@link #copy}. */
    static boolean carriesZipper(
            ServerLevel level,
            BlockPos position,
            BlockState state,
            Direction side) {
        if (level.getBlockEntity(position) == null) {
            // 1.16 holdTick, but for the free cell in front: one can zip onward from inside an opening here.
            // One half of a door or a piston would break without the other, which 1.16 left standing, and no zipper
            // opened a way through a trapdoor there.
            return state.isFaceSturdy(level, position, side)
                    && Halves.otherPart(position, state) == null
                    && !(state.getBlock() instanceof TrapDoorBlock)
                    && isRemovedAsInTheGame(state.getBlock().getClass());
        }
        // 1.16 holdTick: a sturdy side with a free cell in front of it. A sign, a banner or a head has no such side.
        return state.isFaceSturdy(level, position, side)
                && ZipperLeaseData.isOpenSpace(
                        level, position.relative(side));
    }

    /** Everything in the block; null where not all of it would come back. Changes nothing in the world. */
    @Nullable
    static BlockCopy copy(ServerLevel level, BlockPos position) {
        BlockCopy copy = WorldCopies.takeBlock(level, position);
        if (copy == null) {
            return null;
        }
        if (copy.data() == null) {
            return copy.state().hasBlockEntity() ? null : copy;
        }
        return copy.knowsContents()
                        && Halves.other(position, copy.state()) == null
                        && isReturnable(level, copy)
                ? copy
                : null;
    }

    /**
     * To be called before the copy is taken. The game's own menus ask whether their block entity still stands there;
     * one of another mod may go on handing out what the lease holds.
     */
    static void closeMenusNear(ServerLevel level, BlockPos position) {
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (position.closerToCenterThan(
                    player.position(), OpenMenus.REACH_BLOCKS)) {
                WorldCopies.closeMenuOfAnotherMod(player);
            }
        }
    }

    /** Fills the block, which stands there again. What it does not take lies there. */
    static void giveContentsBack(ServerLevel level, BlockCopy copy) {
        if (copy.data() == null) {
            return;
        }
        RuntimeException failure = null;
        if (isReturnable(level, copy)) {
            BlockRestore restore = WorldCopies.prepareBlocks(
                    level, List.of(copy), ProofItems.GO_BACK);
            AtomicRollbackJournal.Outcome outcome =
                    AtomicRollbackJournal.apply(
                            List.of(restore.asJournalEntry("zipper")));
            if (outcome.applied()) {
                restore.commit();
                return;
            }
            failure = outcome.failure();
        }
        LogOnce.warn(LOGGER, copy.state().getBlock(),
                "{} at {} did not take back what was in it before the zipper; it lies there",
                copy.state().getBlock(), copy.pos().toShortString(), failure);
        layContents(level, copy);
    }

    static void layContents(ServerLevel level, BlockCopy copy) {
        WorldCopies.lay(level, copy.pos().getCenter(),
                copy.items(level.registryAccess(), ProofItems.GO_BACK));
    }

    // A block a data pack keeps out of all history is silently left as it is by prepareBlocks.
    private static boolean isReturnable(ServerLevel level, BlockCopy copy) {
        return !WorldCopies.returnable(
                level, List.of(copy), ProofItems.GO_BACK).isEmpty();
    }
}
