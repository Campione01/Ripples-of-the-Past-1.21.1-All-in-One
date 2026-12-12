package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.core.api.history.SilentBlocks;
import rotp.core.util.functions.JojoModUtil;

/** Prepares and applies a single locked block form. The caller owns selection, pricing and payment. */
final class TwohBlockForms {
    private static final TagKey<Block> FORM_FORBIDDEN =
            TagKey.create(Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));

    private TwohBlockForms() {}

    record Preparation(Code code, @Nullable Plan plan) {}

    static Preparation prepare(ServerPlayer actor, Resolution source, Block output, boolean front) {
        return prepare(actor, source, output, front, Direction.UP);
    }

    static Preparation prepare(ServerPlayer actor, Resolution source, Block output, boolean front, Direction face) {
        Resolution destination = source;
        TwohItemWriteTarget dropTarget = null;
        if (!front && source.entity() instanceof ItemEntity drop) {
            Code status = dropStatus(actor, source, drop);
            if (status != Code.OK) {
                return new Preparation(status, null);
            }
            dropTarget = TwohItemWriteTarget.capture(actor, TargetKind.CROSSHAIR, drop);
            BlockPos pos = drop.blockPosition();
            var chunk = loaded(actor.serverLevel(), pos);
            if (dropTarget == null || chunk == null) {
                return new Preparation(Code.TARGET_LOST, null);
            }
            destination = new Resolution(Code.OK, source.distance(), pos, chunk.getBlockState(pos), null);
        }
        boolean replaceable = front || dropTarget != null;
        Code status = sourceStatus(actor, destination, replaceable);
        if (status != Code.OK) {
            return new Preparation(status, null);
        }
        BlockState result = output.defaultBlockState();
        status = outputStatus(actor, destination.position(), destination.state(), result);
        return status == Code.OK ? new Preparation(status, new Plan(actor, destination, result, replaceable, face, dropTarget))
                : new Preparation(status, null);
    }

    private static Code dropStatus(ServerPlayer actor, Resolution target, ItemEntity drop) {
        if (target.code() != Code.OK) {
            return target.code();
        }
        var level = actor.serverLevel();
        if (!drop.isAlive() || drop.level() != level || level.getEntity(drop.getUUID()) != drop || drop.getItem().isEmpty()) {
            return Code.TARGET_LOST;
        }
        if (!level.getWorldBorder().isWithinBounds(drop.blockPosition())) {
            return Code.NO_PERMISSION;
        }
        return ObjectErasure.quote(actor, target).code();
    }

    private static Code sourceStatus(ServerPlayer actor, Resolution source, boolean replaceable) {
        if (source.code() != Code.OK) {
            return source.code();
        }
        var level = actor.serverLevel();
        var pos = source.position();
        var state = source.state();
        if (source.entity() != null || pos == null || state == null) {
            return Code.WRONG_TARGET;
        }
        var chunk = loaded(level, pos);
        if (chunk == null || chunk.getBlockState(pos) != state) {
            return Code.TARGET_LOST;
        }
        if (replaceable ? !state.canBeReplaced() : state.isAir()) {
            return Code.TARGET_LOST;
        }
        if (!actor.mayBuild() || !level.mayInteract(actor, pos)) {
            return Code.NO_PERMISSION;
        }
        return state.isAir() ? Code.OK : ObjectErasure.quote(actor, source).code();
    }

    private static Code outputStatus(ServerPlayer actor, BlockPos pos, BlockState source, BlockState result) {
        var output = result.getBlock();
        if (result.isAir() || BuiltInRegistries.BLOCK.getResourceKey(output).isEmpty()) {
            return Code.WRONG_TARGET;
        }
        if (result.is(FORM_FORBIDDEN)) {
            return Code.FORM_FORBIDDEN;
        }
        var item = ItemCreation.blockItem(output);
        if (item == null && TwohItemForms.ownMaterialsOnly(actor)) {
            return Code.NOT_OWNED;
        }
        var refusal = item == null ? null : TwohItemForms.changeRefusal(actor, item, 1);
        if (refusal != null) {
            return switch (refusal) {
                case SPECIAL -> Code.SPECIAL;
                case NOT_OWNED -> Code.NOT_OWNED;
                case TOO_RARE -> Code.TOO_RARE;
                case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
                case INVALID_COUNT -> Code.WRONG_TARGET;
            };
        }
        // Selecting the same block type must not preserve a source block entity while writing a new state.
        if (source.is(output)) {
            return Code.ALREADY_EXISTS;
        }
        var level = actor.serverLevel();
        return result.canSurvive(level, pos) && level.isUnobstructed(result, pos, CollisionContext.of(actor))
                ? Code.OK : Code.PROTECTED;
    }

    private static @Nullable LevelChunk loaded(ServerLevel level, BlockPos pos) {
        return level.isOutsideBuildHeight(pos) ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    static final class Plan {
        private final ServerLevel level;
        private final UUID author;
        private final BlockPos position;
        private final BlockState source;
        private final @Nullable BlockEntity sourceEntity;
        private final BlockState result;
        private final boolean replaceable;
        private final Direction face;
        private final @Nullable TwohItemWriteTarget dropTarget;
        private boolean attempted;

        private Plan(ServerPlayer actor, Resolution source, BlockState result, boolean replaceable, Direction face,
                @Nullable TwohItemWriteTarget dropTarget) {
            level = actor.serverLevel();
            author = actor.getUUID();
            position = source.position().immutable();
            this.source = source.state();
            sourceEntity = level.getBlockEntity(position);
            this.result = result;
            this.replaceable = replaceable;
            this.face = face;
            this.dropTarget = dropTarget;
        }

        Block output() {
            return result.getBlock();
        }

        BlockPos position() {
            return position;
        }

        @Nullable Item item() {
            return ItemCreation.blockItem(output());
        }

        /** Runs the protection gates at charge start without writing to the world. */
        Code probe(ServerPlayer actor, Resolution target) {
            return attempted ? Code.TARGET_LOST : probeProtection(actor, target);
        }

        Code commit(ServerPlayer actor, Resolution target) {
            if (attempted) {
                return Code.TARGET_LOST;
            }
            attempted = true;
            Code code = probeProtection(actor, target);
            if (code != Code.OK) {
                return code;
            }
            if (dropTarget == null) {
                return SilentBlocks.set(level, position, result) ? Code.OK : Code.PROTECTED;
            }
            var drop = (ItemEntity) target.entity();
            var stack = dropTarget.current(actor, drop);
            if (stack.isEmpty()) {
                return Code.TARGET_LOST;
            }
            // Reserve the unit before the block write can notify observers. A refused write leaves the drop unchanged.
            stack.shrink(1);
            if (!SilentBlocks.set(level, position, result)) {
                stack.grow(1);
                return Code.PROTECTED;
            }
            if (drop.isAlive() && drop.getItem() == stack) {
                if (stack.isEmpty()) {
                    drop.discard();
                } else {
                    drop.setItem(stack.copy());
                }
            }
            return Code.OK;
        }

        private Code probeProtection(ServerPlayer actor, Resolution target) {
            Code code = check(actor, target);
            if (code != Code.OK) {
                return code;
            }
            boolean breakAllowed = source.isAir() ? JojoModUtil.canEntityDestroy(level, position, source, actor)
                    : ObjectErasure.permitted(actor, destination(target));
            if (!breakAllowed) {
                return Code.NO_PERMISSION;
            }
            code = check(actor, target);
            if (code != Code.OK) {
                return code;
            }
            if (!TwohBlockPlaceProbe.allows(actor, position, result, face)) {
                return Code.NO_PERMISSION;
            }
            return check(actor, target);
        }

        private Code check(ServerPlayer actor, Resolution target) {
            if (actor.serverLevel() != level || !author.equals(actor.getUUID()) || !level.getServer().isSameThread()) {
                return Code.TARGET_LOST;
            }
            if (target.code() != Code.OK) {
                return target.code();
            }
            var destination = destination(target);
            if (!position.equals(destination.position()) || destination.state() != source) {
                return Code.TARGET_LOST;
            }
            Code code = sourceStatus(actor, destination, replaceable);
            if (code != Code.OK) {
                return code;
            }
            if (level.getBlockEntity(position) != sourceEntity) {
                return Code.TARGET_LOST;
            }
            code = outputStatus(actor, position, source, result);
            if (code != Code.OK || dropTarget == null) {
                return code;
            }
            if (!(target.entity() instanceof ItemEntity drop) || !position.equals(drop.blockPosition())) {
                return Code.TARGET_LOST;
            }
            code = dropStatus(actor, target, drop);
            if (code != Code.OK) {
                return code;
            }
            return dropTarget.current(actor, drop).isEmpty() ? Code.TARGET_LOST : Code.OK;
        }

        private Resolution destination(Resolution target) {
            return dropTarget == null ? target : new Resolution(target.code(), target.distance(), position, source, null);
        }
    }
}
