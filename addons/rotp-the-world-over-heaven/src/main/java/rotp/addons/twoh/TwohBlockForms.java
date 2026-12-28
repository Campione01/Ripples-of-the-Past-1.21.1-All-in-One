package rotp.addons.twoh;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.undo.PlacedBlocks;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.util.functions.JojoModUtil;

/** Prepares and applies a single locked block form. The caller owns selection, pricing and payment. */
final class TwohBlockForms {
    static final TagKey<Block> FORM_FORBIDDEN =
            TagKey.create(Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));

    private TwohBlockForms() {}

    record Preparation(Code code, @Nullable Plan plan) {}

    static Preparation prepare(ServerPlayer actor, Resolution source, Block output, boolean front) {
        return prepare(actor, source, output, front, Direction.UP);
    }

    static Preparation prepare(ServerPlayer actor, Resolution source, Block output, boolean front, Direction face) {
        Resolution destination = source;
        Entity thing = front ? null : source.entity();
        TwohItemWriteTarget dropTarget = null;
        if (thing != null) {
            Code status = thingStatus(actor, source);
            if (status != Code.OK) {
                return new Preparation(status, null);
            }
            dropTarget = thing instanceof ItemEntity ? TwohItemWriteTarget.capture(actor, TargetKind.CROSSHAIR, thing) : null;
            BlockPos pos = cellOf(actor.serverLevel(), thing);
            if (pos == null) {
                return new Preparation(Code.POSITION_UNSAFE, null);
            }
            destination = new Resolution(Code.OK, source.distance(), pos, actor.serverLevel().getBlockState(pos), null);
        }
        boolean replaceable = front || thing != null;
        Code status = sourceStatus(actor, destination, replaceable);
        if (status != Code.OK) {
            return new Preparation(status, null);
        }
        BlockState result = output.defaultBlockState();
        status = outputStatus(actor, destination.state(), result);
        if (status != Code.OK) {
            return new Preparation(status, null);
        }
        var being = front ? null : ObjectErasure.being(actor.serverLevel(), source).map(RecordView::id).orElse(null);
        List<Part> parts;
        if (being != null) {
            // It looks for its room itself.
            parts = List.of(new Part(destination.position(), result));
            status = TwohLivingForms.code(ConversionService.reshapeRefusal(actor, being, ConversionResult.block(result),
                    Vec3.atBottomCenterOf(destination.position())));
        } else {
            parts = room(actor, destination.position(), destination.state(), result, thing);
            if (parts.isEmpty()) status = Code.POSITION_UNSAFE;
        }
        return status == Code.OK ? new Preparation(status, new Plan(actor, destination, parts, replaceable, face, thing, dropTarget, being))
                : new Preparation(status, null);
    }

    private static Code thingStatus(ServerPlayer actor, Resolution target) {
        if (target.code() != Code.OK) {
            return target.code();
        }
        if (target.entity() == null || !ObjectErasure.isThere(actor.serverLevel(), target.entity())) {
            return Code.TARGET_LOST;
        }
        if (!actor.serverLevel().getWorldBorder().isWithinBounds(target.entity().blockPosition())) {
            return Code.NO_PERMISSION;
        }
        return ObjectErasure.gate(actor, target);
    }

    /** The cell a thing's block comes into: its own, or the one above where it stands in a carpet or a slab. Null when neither gives way. */
    private static @Nullable BlockPos cellOf(ServerLevel level, Entity thing) {
        var own = thing instanceof HangingEntity hung ? hung.getPos() : thing.blockPosition();
        return Stream.of(own, own.above()).filter(pos -> loaded(level, pos) != null && level.getBlockState(pos).canBeReplaced())
                .findFirst().orElse(null);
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
        // Water or grass that a new block would take the place of.
        if (replaceable && ConversionService.holds(level, pos)) {
            return Code.BEING_INSIDE;
        }
        return state.isAir() ? Code.OK : ObjectErasure.gate(actor, source);
    }

    private static Code outputStatus(ServerPlayer actor, BlockState source, BlockState result) {
        var output = result.getBlock();
        if (result.isAir() || BuiltInRegistries.BLOCK.getResourceKey(output).isEmpty()) {
            return Code.WRONG_TARGET;
        }
        if (result.is(FORM_FORBIDDEN) || !FormTrials.makes(actor.server, output)) {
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
        return source.is(output) ? Code.ALREADY_EXISTS : Code.OK;
    }

    /** Every cell of the whole block with what comes into it, its foot or lower half first; empty where it has no room or no hold. */
    private static List<Part> room(ServerPlayer actor, BlockPos pos, BlockState source, BlockState block, @Nullable Entity thing) {
        var level = actor.serverLevel();
        return PlacedBlocks.layouts(level, pos, source, block, actor.getDirection())
                .filter(parts -> parts.stream().allMatch(part -> part.pos().equals(pos) || isFree(actor, pos, source, part.pos())))
                .map(parts -> parts.stream().map(part -> new Part(part.pos(),
                        PlacedBlocks.fitting(part.state(), level.getBlockState(part.pos())))).toList())
                .filter(parts -> stands(actor, parts, thing)).findFirst().orElse(List.of());
    }

    /** Whether the second cell of a block has room for it: what is there gives way, or is the rest of what he changes. */
    private static boolean isFree(ServerPlayer actor, BlockPos pos, BlockState source, BlockPos other) {
        var level = actor.serverLevel();
        var chunk = loaded(level, other);
        if (chunk == null || !level.mayInteract(actor, other) || ConversionService.holds(level, other)) {
            return false;
        }
        var there = chunk.getBlockState(other);
        return there.isAir() || PlacedBlocks.isRest(pos, source, other, there) || there.canBeReplaced()
                && ObjectErasure.gate(actor, new Resolution(Code.OK, 0, other, there, null)) == Code.OK;
    }

    /** @param thing what the block is made of, and so never in its way; nor is who rides on it */
    private static boolean stands(ServerPlayer actor, List<Part> parts, @Nullable Entity thing) {
        var level = actor.serverLevel();
        return parts.getFirst().state().canSurvive(level, parts.getFirst().pos()) && parts.stream().allMatch(part ->
                level.isUnobstructed(thing, part.state().getCollisionShape(level, part.pos(), CollisionContext.of(actor))
                        .move(part.pos().getX(), part.pos().getY(), part.pos().getZ())));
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
        private final List<Part> parts;
        /** What stood in each of their cells. */
        private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        private final boolean replaceable;
        private final Direction face;
        /** The thing it is made of; null for a block or for nothing. */
        private final @Nullable UUID thing;
        /** What that is, if it is a drop. */
        private final @Nullable TwohItemWriteTarget dropTarget;
        /** The newest overwrite of the being that the block or the thing is. */
        private final @Nullable UUID being;
        private boolean permitted;
        private boolean attempted;
        private @Nullable UUID reshaped;

        private Plan(ServerPlayer actor, Resolution source, List<Part> parts, boolean replaceable, Direction face,
                @Nullable Entity thing, @Nullable TwohItemWriteTarget dropTarget, @Nullable UUID being) {
            level = actor.serverLevel();
            author = actor.getUUID();
            position = source.position().immutable();
            this.source = source.state();
            sourceEntity = level.getBlockEntity(position);
            this.parts = parts;
            for (var part : parts) {
                before.put(part.pos(), level.getBlockState(part.pos()));
            }
            this.replaceable = replaceable;
            this.face = face;
            this.thing = thing == null ? null : thing.getUUID();
            this.dropTarget = dropTarget;
            this.being = being;
        }

        Block output() {
            return parts.getFirst().state().getBlock();
        }

        /** The cell he aims at. */
        BlockPos position() {
            return position;
        }

        /** All the cells it takes. */
        Set<BlockPos> cells() {
            return before.keySet();
        }

        @Nullable Item item() {
            return ItemCreation.blockItem(output());
        }

        /** The overwrite its commit has put on a being; null without one. */
        @Nullable UUID reshaped() {
            return reshaped;
        }

        /** Asks the protection gates, once for each plan: they answer to made-up break and place events. */
        Code probe(ServerPlayer actor, Resolution target) {
            if (attempted) {
                return Code.TARGET_LOST;
            }
            Code code = probeProtection(actor, target);
            permitted = code == Code.OK;
            return code;
        }

        Code commit(ServerPlayer actor, Resolution target, WriteRun run) {
            if (attempted) {
                return Code.TARGET_LOST;
            }
            attempted = true;
            Code code = permitted ? check(actor, target) : probeProtection(actor, target);
            if (code != Code.OK) {
                return code;
            }
            if (being != null) {
                var outcome = ConversionService.reshape(actor, being, ConversionResult.block(output().defaultBlockState()),
                        FormAnswers.NONE.withSeconds(run.seconds()), Vec3.atBottomCenterOf(position), run.realm());
                reshaped = outcome.recordId();
                return TwohLivingForms.code(outcome.code());
            }
            if (dropTarget == null) {
                if (!write(run)) return Code.PROTECTED;
                // As with half a door: with both of them there, the caller takes the block back.
                if (thing != null && !run.take(target.entity())) {
                    throw new IllegalStateException(target.entity() + " did not go for " + output());
                }
                return Code.OK;
            }
            var drop = (ItemEntity) target.entity();
            var stack = dropTarget.current(actor, drop);
            if (stack.isEmpty()) {
                return Code.TARGET_LOST;
            }
            var spent = stack.copyWithCount(1);
            // Reserve the unit before the block write can notify observers. A refused write leaves the drop unchanged.
            stack.shrink(1);
            boolean filled = false;
            try {
                filled = write(run);
            } finally {
                if (!filled) stack.grow(1);
            }
            if (!filled) return Code.PROTECTED;
            run.spent(drop, spent);
            if (drop.isAlive() && drop.getItem() == stack) {
                if (stack.isEmpty()) {
                    drop.discard();
                } else {
                    drop.setItem(stack.copy());
                }
            }
            return Code.OK;
        }

        /** Half a door is no result: with an exception the caller takes back what the run has written. */
        private boolean write(WriteRun run) {
            var here = parts.stream().filter(part -> part.pos().equals(position)).findFirst().orElseThrow();
            if (!(replaceable ? run.fill(position, here.state()) : run.set(position, here.state()))) {
                return false;
            }
            for (var part : parts) {
                if (part != here && !run.fill(part.pos(), part.state())) {
                    throw new IllegalStateException("Only half of " + output() + " could be written, not " + part.pos());
                }
            }
            return true;
        }

        private Code probeProtection(ServerPlayer actor, Resolution target) {
            Code code = check(actor, target);
            if (code != Code.OK) {
                return code;
            }
            boolean probeLand = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
            for (var cell : before.entrySet()) {
                boolean breakAllowed;
                if (cell.getValue().isAir()) {
                    // Vacant destinations still obey the core block toggle, but have nothing to erase.
                    breakAllowed = probeLand ? JojoModUtil.canEntityDestroy(level, cell.getKey(), cell.getValue(), actor)
                            : JojoModUtil.breakingBlocksEnabled(level, actor);
                } else {
                    breakAllowed = ObjectErasure.permitted(actor,
                            new Resolution(target.code(), target.distance(), cell.getKey(), cell.getValue(), null));
                }
                if (!breakAllowed) {
                    return Code.NO_PERMISSION;
                }
            }
            code = check(actor, target);
            if (code != Code.OK || !probeLand) {
                return code;
            }
            for (var part : parts) {
                if (!TwohBlockPlaceProbe.allows(actor, part.pos(), part.state(), face)) {
                    return Code.NO_PERMISSION;
                }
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
            code = outputStatus(actor, source, output().defaultBlockState());
            if (code == Code.OK && thing != null) {
                code = thingStatus(actor, target);
                if (code == Code.OK && (!thing.equals(target.entity().getUUID()) || !position.equals(cellOf(level, target.entity()))
                        || dropTarget != null && dropTarget.current(actor, target.entity()).isEmpty())) {
                    code = Code.TARGET_LOST;
                }
            }
            return code == Code.OK && being == null && !hasRoom(actor, thing == null ? null : target.entity()) ? Code.POSITION_UNSAFE : code;
        }

        private boolean hasRoom(ServerPlayer actor, @Nullable Entity source) {
            for (var cell : before.entrySet()) {
                if (!cell.getKey().equals(position) && !(isFree(actor, position, this.source, cell.getKey())
                        && level.getBlockState(cell.getKey()) == cell.getValue())) {
                    return false;
                }
            }
            return stands(actor, parts, source);
        }

        private Resolution destination(Resolution target) {
            return thing == null ? target : new Resolution(target.code(), target.distance(), position, source, null);
        }
    }
}
