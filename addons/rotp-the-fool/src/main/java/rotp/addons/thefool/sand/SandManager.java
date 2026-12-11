package rotp.addons.thefool.sand;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import rotp.addons.thefool.TheFoolConfig;

/**
 * The donor's sand reservoir: the reservoir pays first, then sand and red sand in inventory slots 0..35 and the offhand, then
 * the nearest loaded sand blocks of the world. Server only; a client's count is a display, never an authorization.
 */
public final class SandManager {
    // The HUD's count only: game time, level and count. Payment never reads it.
    private static final Map<UUID, long[]> WORLD_SCAN_CACHE = new ConcurrentHashMap<>();

    private SandManager() {}

    private static TheFoolConfig cfg() {
        return TheFoolConfig.COMMON;
    }

    public static boolean isSandBlock(BlockState state) {
        return state.is(Blocks.SAND) || state.is(Blocks.RED_SAND);
    }

    public static boolean isSandItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.SAND) || stack.is(Items.RED_SAND));
    }

    public static boolean isFree(LivingEntity entity) {
        return cfg().creativeFree.get() && entity instanceof Player player && player.getAbilities().instabuild;
    }

    public static int countInventoryBlocks(LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (isSandItem(stack)) {
                count += stack.getCount();
            }
        }
        ItemStack off = player.getOffhandItem();
        if (isSandItem(off)) {
            count += off.getCount();
        }
        return count;
    }

    private static boolean canUseWorldSand(LivingEntity entity) {
        return cfg().useWorldSand.get() && !entity.level().isClientSide();
    }

    private static List<BlockPos> findWorldSand(LivingEntity entity, int limit, boolean sortByDistance) {
        List<BlockPos> result = new ArrayList<>();
        if (!canUseWorldSand(entity) || limit <= 0) {
            return result;
        }
        Level level = entity.level();
        int r = cfg().worldRadius.get();
        double rSq = (double) r * r;
        BlockPos center = entity.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > rSq) {
                        continue;
                    }
                    pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    // the level's own build limits and loaded chunks only: no chunk is loaded for sand
                    if (!level.isOutsideBuildHeight(pos) && level.isLoaded(pos) && isSandBlock(level.getBlockState(pos))) {
                        result.add(pos.immutable());
                        if (!sortByDistance && result.size() >= limit) {
                            return result;
                        }
                    }
                }
            }
        }
        if (sortByDistance) {
            result.sort(Comparator.comparingDouble(p -> p.distSqr(center)));
            if (result.size() > limit * 4) {
                result = new ArrayList<>(result.subList(0, limit * 4));
            }
        }
        return result;
    }

    public static int countWorldBlocksCached(LivingEntity entity) {
        if (!canUseWorldSand(entity)) {
            return 0;
        }
        long now = entity.level().getGameTime();
        long levelKey = entity.level().dimension().location().hashCode();
        long[] cached = WORLD_SCAN_CACHE.get(entity.getUUID());
        if (cached != null && cached[2] == levelKey && now >= cached[0]
                && now - cached[0] < cfg().worldScanIntervalTicks.get()) {
            return (int) cached[1];
        }
        int count = findWorldSand(entity, 100000, false).size();
        WORLD_SCAN_CACHE.put(entity.getUUID(), new long[] {now, count, levelKey});
        return count;
    }

    public static void forgetOwner(UUID uuid) {
        WORLD_SCAN_CACHE.remove(uuid);
    }

    public static boolean canAfford(LivingEntity entity, int units) {
        if (units <= 0 || isFree(entity)) {
            return true;
        }
        int reservoir = SandData.getReservoir(entity);
        if (reservoir >= units) {
            return true;
        }
        int per = cfg().unitsPerBlock.get();
        int blocksNeeded = ceilDiv(units - reservoir, per);
        int inv = countInventoryBlocks(entity);
        if (inv >= blocksNeeded) {
            return true;
        }
        int stillNeeded = blocksNeeded - inv;
        return findWorldSand(entity, stillNeeded, false).size() >= stillNeeded;
    }

    public static int totalAvailableUnits(LivingEntity entity) {
        int per = cfg().unitsPerBlock.get();
        long total = SandData.getReservoir(entity);
        total += (long) countInventoryBlocks(entity) * per;
        total += (long) countWorldBlocksCached(entity) * per;
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    public static boolean hasAnySand(LivingEntity entity) {
        if (isFree(entity) || SandData.getReservoir(entity) > 0) {
            return true;
        }
        return countInventoryBlocks(entity) > 0 || countWorldBlocksCached(entity) > 0;
    }

    public static boolean consume(LivingEntity entity, int units) {
        if (entity.level().isClientSide()) {
            return false;
        }
        if (units <= 0 || isFree(entity)) {
            return true;
        }
        int reservoir = SandData.getReservoir(entity);
        if (reservoir >= units) {
            SandData.setReservoir(entity, reservoir - units);
            return true;
        }
        int per = cfg().unitsPerBlock.get();
        int blocksNeeded = ceilDiv(units - reservoir, per);
        int fromInventory = Math.min(countInventoryBlocks(entity), blocksNeeded);
        int fromWorld = blocksNeeded - fromInventory;
        List<BlockPos> worldBlocks = new ArrayList<>();
        if (fromWorld > 0) {
            for (BlockPos pos : findWorldSand(entity, fromWorld, true)) {
                if (worldBlocks.size() >= fromWorld) {
                    break;
                }
                if (mayTakeSand(entity, pos)) {
                    worldBlocks.add(pos);
                }
            }
            if (worldBlocks.size() < fromWorld) {
                return false;
            }
        }
        // Local correction: the donor counted a world block as paid whatever destroyBlock returned. Only a block that is
        // still sand and really goes pays; what was taken before a failure is kept in the reservoir, never lost or minted.
        int taken = 0;
        for (BlockPos pos : worldBlocks) {
            if (isSandBlock(entity.level().getBlockState(pos)) && entity.level().destroyBlock(pos, false)) {
                taken++;
            }
        }
        WORLD_SCAN_CACHE.remove(entity.getUUID());
        int max = cfg().reservoirMax.get();
        if (taken < fromWorld) {
            SandData.setReservoir(entity, Math.min(reservoir + taken * per, max));
            return false;
        }
        if (fromInventory > 0) {
            removeFromInventory(entity, fromInventory);
        }
        int newReservoir = reservoir + blocksNeeded * per - units;
        SandData.setReservoir(entity, Math.min(newReservoir, max));
        return true;
    }

    public static void refund(LivingEntity entity, int units) {
        if (!entity.level().isClientSide() && units > 0 && !isFree(entity)) {
            int max = cfg().reservoirMax.get();
            SandData.setReservoir(entity, Math.min(SandData.getReservoir(entity) + units, max));
        }
    }

    private static boolean mayTakeSand(LivingEntity entity, BlockPos pos) {
        Level level = entity.level();
        BlockState state = level.getBlockState(pos);
        if (!isSandBlock(state)) {
            return false;
        }
        if (entity instanceof ServerPlayer player) {
            if (level instanceof ServerLevel serverLevel && serverLevel.mayInteract(player, pos)
                    && !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer())) {
                return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player)).isCanceled();
            }
            return false;
        }
        return level instanceof ServerLevel serverLevel && EventHooks.canEntityGrief(serverLevel, entity);
    }

    private static void removeFromInventory(LivingEntity entity, int blocks) {
        Player player = (Player) entity;
        int left = blocks;
        for (int i = 0; i < 36 && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (isSandItem(stack)) {
                int take = Math.min(stack.getCount(), left);
                stack.shrink(take);
                left -= take;
            }
        }
        ItemStack off = player.getOffhandItem();
        if (left > 0 && isSandItem(off)) {
            int take = Math.min(off.getCount(), left);
            off.shrink(take);
        }
        player.getInventory().setChanged();
    }

    private static int ceilDiv(int a, int b) {
        return (a + b - 1) / b;
    }
}
