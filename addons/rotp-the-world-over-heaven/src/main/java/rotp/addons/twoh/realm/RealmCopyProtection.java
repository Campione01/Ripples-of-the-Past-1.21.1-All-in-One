package rotp.addons.twoh.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.PumpkinBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import rotp.addons.twoh.TwohRealm;

/** Denies native item and movement paths for block states copied into Heaven. */
public final class RealmCopyProtection {
    /** Applied by the required server-side copy protection mixin configuration. */
    public interface Installed {}

    private RealmCopyProtection() {}

    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, BlockDropsEvent.class, RealmCopyProtection::onBlockDrops);
        bus.addListener(RealmCopyProtection::onRightClickBlock);
        bus.addListener(RealmCopyProtection::onExplosion);
        bus.addListener(RealmCopyProtection::onPiston);
    }

    public static boolean protects(Level level, BlockPos pos) {
        return level instanceof ServerLevel serverLevel && isHeaven(level) && RealmRealityCopy.isCopied(serverLevel, pos);
    }

    public static boolean protects(Level level, BlockPos pos, BlockState state) {
        return level instanceof ServerLevel serverLevel && isHeaven(level)
                && RealmRealityCopy.isCopied(serverLevel, pos, state);
    }

    private static boolean isHeaven(Level level) {
        return level.dimension().equals(TwohRealm.DIMENSION);
    }

    private static void onBlockDrops(BlockDropsEvent event) {
        if (protects(event.getLevel(), event.getPos(), event.getState())) {
            event.setCanceled(true);
        }
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (!protects(level, pos)) {
            return;
        }
        Block block = level.getBlockState(pos).getBlock();
        // These block states can yield items directly. Copied beds also stay intact when used.
        if (block instanceof WorldlyContainerHolder || block instanceof BeehiveBlock
                || block instanceof FlowerPotBlock || block instanceof AbstractCauldronBlock
                || block instanceof PumpkinBlock || block instanceof BedBlock) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level && isHeaven(level)) {
            event.getAffectedBlocks().removeIf(pos -> RealmRealityCopy.isCopied(level, pos));
        }
    }

    private static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !isHeaven(level)) {
            return;
        }
        if (RealmRealityCopy.isCopied(level, event.getPos())) {
            event.setCanceled(true);
            return;
        }
        // The event supplies an unresolved structure. Its push list includes blocks pulled by sticky pistons.
        var structure = event.getStructureHelper();
        if (structure != null && structure.resolve()
                && structure.getToPush().stream().anyMatch(pos -> RealmRealityCopy.isCopied(level, pos))) {
            event.setCanceled(true);
        }
    }
}
