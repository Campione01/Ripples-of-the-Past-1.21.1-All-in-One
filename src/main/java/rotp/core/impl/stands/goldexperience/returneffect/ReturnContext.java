package rotp.core.impl.stands.goldexperience.returneffect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

record ReturnContext(ServerLevel level, Mob lifeform, @Nullable ServerPlayer creator,
        @Nullable Entity target, boolean touched) {

    Vec3 origin() {
        return lifeform.position();
    }

    BlockPos pos() {
        return lifeform.blockPosition();
    }

    Vec3 aim() {
        Vec3 delta = target.getBoundingBox().getCenter().subtract(origin());
        return delta.lengthSqr() > 1.0E-8 ? delta.normalize() : lifeform.getLookAngle();
    }

    boolean canInteract(BlockPos pos, ItemStack source) {
        if (!level.hasChunkAt(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        return creator == null || level.mayInteract(creator, pos) && creator.mayUseItemAt(pos, Direction.UP, source);
    }

    boolean permits(BlockPos pos, ItemStack source) {
        return canInteract(pos, source) && (creator != null || EventHooks.canEntityGrief(level, lifeform));
    }

    boolean place(BlockPos pos, ItemStack source, BooleanSupplier action) {
        if (!permits(pos, source) || level.captureBlockSnapshots) {
            return false;
        }
        int first = level.capturedBlockSnapshots.size();
        List<BlockSnapshot> changes = new ArrayList<>();
        boolean captureDrops = Block.capturedDrops == null;
        if (captureDrops) {
            Block.beginCapturingDrops();
        }
        List<ItemEntity> drops = Block.capturedDrops;
        int firstDrop = drops.size();
        boolean allowed = false;
        try {
            level.captureBlockSnapshots = true;
            boolean placed;
            try {
                placed = action.getAsBoolean();
            } finally {
                level.captureBlockSnapshots = false;
                var captured = level.capturedBlockSnapshots.subList(first, level.capturedBlockSnapshots.size());
                changes.addAll(captured);
                captured.clear();
            }
            Entity actor = creator != null ? creator : lifeform;
            allowed = placed && switch (changes.size()) {
                case 0 -> true;
                case 1 -> !EventHooks.onBlockPlace(actor, changes.getFirst(), Direction.UP);
                default -> !EventHooks.onMultiBlockPlace(actor, changes, Direction.UP);
            };
        } finally {
            if (captureDrops) {
                Block.stopCapturingDrops();
            }
            if (!allowed) {
                drops.subList(firstDrop, drops.size()).clear();
                boolean wasRestoring = level.restoringBlockSnapshots;
                level.restoringBlockSnapshots = true;
                try {
                    for (BlockSnapshot change : changes.reversed()) {
                        change.restore(change.getFlags() | Block.UPDATE_CLIENTS);
                    }
                } finally {
                    level.restoringBlockSnapshots = wasRestoring;
                }
            }
        }
        if (allowed) {
            if (captureDrops) {
                drops.forEach(level::addFreshEntity);
            }
            for (BlockSnapshot change : changes) {
                var current = level.getBlockState(change.getPos());
                if (change.getState() != current) {
                    current.onPlace(level, change.getPos(), change.getState(), false);
                    level.markAndNotifyBlock(change.getPos(), level.getChunkAt(change.getPos()),
                            change.getState(), current, change.getFlags(), 512);
                }
            }
        }
        return allowed;
    }
}
