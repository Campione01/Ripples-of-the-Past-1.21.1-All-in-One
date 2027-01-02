package rotp.addons.tubularbells;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.util.functions.JojoModUtil;

/** One selection for both preview and payment. No virtual stock, including in creative mode. */
final class Metal {
    private static final TagKey<Item> SMALL = metal("small_metal");
    private static final TagKey<Item> SHEETS = metal("sheet_metal");
    private static final TagKey<Item> SPIKES = metal("spiked_metal");
    private static final TagKey<Item> GEAR = metal("metal_gear");
    private static final double REACH = 4.0;

    private Metal() {}

    static double reach(Player player) {
        return Math.min(REACH * StandUserSize.stand(player).reachScale(), player.blockInteractionRange());
    }

    private static TagKey<Item> metal(String name) {
        return TagKey.create(Registries.ITEM, TubularBellsAddon.id(name));
    }

    /** One breath, one source. Retire it before calling out to break-event listeners. */
    static final class Stock {
        private final LivingEntity owner;
        private final BalloonForm form;
        private final int count;
        private final ItemStack material;
        private BooleanSupplier payment;
        private Placed placed;

        private Stock(LivingEntity owner, BalloonForm form, int count, ItemStack material, BooleanSupplier payment) {
            this.owner = owner;
            this.form = form;
            this.count = count;
            this.material = material;
            this.payment = payment;
        }

        private Stock(LivingEntity owner, ItemStack stack, EquipmentSlot slot, int wear, BalloonForm form, int count) {
            this(owner, form, count, wear == 0 ? stack : ItemStack.EMPTY,
                    () -> takeCarried(owner, stack, slot, wear));
        }

        BalloonForm form() {
            return form;
        }

        int count() {
            return count;
        }

        ItemStack material() {
            return material.copyWithCount(1);
        }

        boolean takes(BlockPos pos) {
            return placed != null && (placed.hit.getBlockPos().equals(pos)
                    || placed.state.is(Blocks.IRON_DOOR) && placed.otherHalf().equals(pos));
        }

        boolean consume(LivingEntity user) {
            if (payment == null || user != owner || !user.isAlive() || user.level().isClientSide()) return false;
            BooleanSupplier commit = payment;
            payment = null;
            return commit.getAsBoolean();
        }
    }

    private static boolean takeCarried(LivingEntity user, ItemStack stack, EquipmentSlot slot, int wear) {
        if (stack.isEmpty()) return false;
        if (wear == 0) {
            // An identical replacement in a vacated slot is a different piece of metal.
            if (stack != user.getMainHandItem() && stack != user.getOffhandItem()
                    && !(user instanceof Player player && player.getInventory().items.stream().anyMatch(s -> s == stack))) {
                return false;
            }
            stack.shrink(1);
        } else {
            if (user.getItemBySlot(slot) != stack || !canWear(stack, wear)) return false;
            // Material is removed even on enchanted tools and in creative mode.
            int damage = stack.getDamageValue() + wear;
            if (damage == stack.getMaxDamage()) {
                Item broken = stack.getItem();
                stack.shrink(1);
                user.onEquippedItemBroken(broken, slot);
            } else {
                stack.setDamageValue(damage);
            }
        }
        if (user instanceof Player player) player.getInventory().setChanged();
        return true;
    }

    private static boolean canWear(ItemStack stack, int wear) {
        return stack.is(GEAR) && stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() >= wear;
    }

    static boolean available(LivingEntity user, BalloonForm form) {
        return select(user, form) != null;
    }

    static boolean shines(ItemStack stack) {
        return stack.is(SMALL) || stack.is(SHEETS) || stack.is(SPIKES) || stack.is(GEAR);
    }

    static Stock select(LivingEntity user, BalloonForm form) {
        if (user instanceof ServerPlayer player && (form.trap() || form == BalloonForm.SWAN)) {
            Placed placed = aimedMetal(player, form);
            // An aimed source is an explicit choice. A refusal must never spend a carried item instead.
            if (placed != null) return placed.select(player);
        }
        List<ItemStack> items = new ArrayList<>();
        items.add(user.getMainHandItem());
        items.add(user.getOffhandItem());
        if (user instanceof Player player) {
            items.addAll(player.getInventory().items);
        }
        boolean small = form == BalloonForm.DOG || form == BalloonForm.CUSHION;
        if (small) {
            for (ItemStack stack : items) {
                if (!stack.isEmpty() && stack.is(SMALL)) return new Stock(user, stack, null, 0, form, 1);
            }
        }
        for (ItemStack stack : items) {
            if (stack.isEmpty()) continue;
            if (form.trap() && stack.is(SPIKES)) return new Stock(user, stack, null, 0, BalloonForm.SPIKE, 1);
            if (stack.is(SHEETS)) {
                return new Stock(user, stack, null, 0, form.trap() ? BalloonForm.PLATE : form,
                        form == BalloonForm.DOG ? 3 : form == BalloonForm.SWAN ? 2 : 1);
            }
        }
        if (form.trap()) return null;
        int wear = small ? 2 : 3;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = user.getItemBySlot(slot);
            if (canWear(stack, wear)) {
                return new Stock(user, stack, slot, wear, form, form == BalloonForm.SWAN ? 2 : 1);
            }
        }
        return null;
    }

    private static Placed aimedMetal(ServerPlayer player, BalloonForm requested) {
        ServerLevel level = player.serverLevel();
        double reach = reach(player);
        if (!(player.pick(reach, 1, false) instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !FinishedChunks.isReady(level, hit.getBlockPos())) return null;
        BlockState state = level.getBlockState(hit.getBlockPos());
        BalloonForm form;
        if (state.is(Blocks.IRON_BARS) || state.is(Blocks.CHAIN)) {
            if (!requested.trap()) return null;
            form = BalloonForm.SPIKE;
        } else if (state.is(Blocks.IRON_DOOR) || state.is(Blocks.IRON_TRAPDOOR)
                || state.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) {
            form = requested.trap() ? BalloonForm.PLATE : BalloonForm.SWAN;
        } else {
            return null;
        }
        return new Placed(level, hit, state, form);
    }

    private record Placed(ServerLevel level, BlockHitResult hit, BlockState state, BalloonForm form) {
        private Stock select(ServerPlayer player) {
            if (!player.mayBuild() || player.isSpectator() || !intact()
                    || !JojoModUtil.breakingBlocksEnabled(level, player)) return null;
            Stock stock = new Stock(player, form, form == BalloonForm.SWAN ? 2 : 1, new ItemStack(state.getBlock()),
                    () -> take(player));
            stock.placed = this;
            return stock;
        }

        private BlockPos otherHalf() {
            return hit.getBlockPos().relative(state.getValue(DoorBlock.HALF).getDirectionToOther());
        }

        private boolean intact() {
            BlockPos pos = hit.getBlockPos();
            return FinishedChunks.isReadyWithNeighbours(level, pos) && level.getBlockState(pos) == state
                    && (!state.is(Blocks.IRON_DOOR) || level.getBlockState(otherHalf()) == state.cycle(DoorBlock.HALF));
        }

        private boolean reachable(ServerPlayer player) {
            if (player.level() != level || !player.mayBuild() || player.isSpectator() || !intact()) return false;
            Vec3 eye = player.getEyePosition();
            double reach = reach(player);
            if (eye.distanceToSqr(hit.getLocation()) > reach * reach) return false;
            // Turning to aim the trap is allowed. The original contact must still be accessible.
            Vec3 inside = hit.getLocation().relative(hit.getDirection().getOpposite(), 1.0E-4);
            BlockHitResult trace = level.clip(new ClipContext(eye, inside, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, player));
            return trace.getType() == HitResult.Type.BLOCK && trace.getBlockPos().equals(hit.getBlockPos());
        }

        private boolean permitted(ServerPlayer player, BlockPos pos, BlockState expected) {
            if (level.getBlockState(pos) != expected || !JojoModUtil.canEntityDestroy(level, pos, expected, player)) {
                return false;
            }
            var event = CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, expected);
            return !event.isCanceled();
        }

        private boolean take(ServerPlayer player) {
            BlockPos pos = hit.getBlockPos();
            if (!reachable(player) || !permitted(player, pos, state)) return false;
            boolean door = state.is(Blocks.IRON_DOOR);
            if (door && !permitted(player, otherHalf(), state.cycle(DoorBlock.HALF))) return false;
            // Protection listeners may have changed the block or moved the player.
            if (!reachable(player)) return false;
            if (!door) return level.removeBlock(pos, false);

            BlockPos lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
            BlockPos upper = lower.above();
            // Defer shape updates until both halves are gone. A normal upper-half removal
            // would break the lower half through a neighbor update and drop another door.
            BlockState air = Blocks.AIR.defaultBlockState();
            if (!level.setBlock(upper, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return false;
            BlockState bottom = state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
            if (level.getBlockState(lower) != bottom || !level.removeBlock(lower, false)) {
                if (level.isEmptyBlock(upper) && level.getBlockState(lower) == bottom) {
                    level.setBlockAndUpdate(upper, bottom.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
                }
                return false;
            }
            level.updateNeighborsAt(upper, Blocks.IRON_DOOR);
            air.updateNeighbourShapes(level, upper, Block.UPDATE_ALL);
            return true;
        }
    }
}
