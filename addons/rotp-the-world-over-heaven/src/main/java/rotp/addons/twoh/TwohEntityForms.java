package rotp.addons.twoh;

import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.FormBodies;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.HungThings;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.overwrite.undo.WriteRun;

/** Makes a creature or a thing of a block, of a thing or of one item. The caller owns selection, pricing and payment. */
final class TwohEntityForms {
    /** What he holds has no place of its own in the world. */
    static final Resolution HAND = new Resolution(Code.OK, 0, null, null, null);

    private TwohEntityForms() {}

    record Preparation(Code code, @Nullable Plan plan) {}

    /**
     * @param stack  the drop or what he holds, as it was when he pressed; null for a block and for a thing
     * @param living whether a creature comes out of it
     */
    static Preparation prepare(ServerPlayer author, Resolution source, @Nullable TwohItemWriteTarget stack, EntityType<?> output,
            boolean living) {
        var plan = new Plan(source, source.position() == null ? null : author.serverLevel().getBlockEntity(source.position()), stack,
                output, living);
        var code = plan.status(author, source);
        if (code == Code.OK) code = plan.placeStatus(author);
        return new Preparation(code, code == Code.OK ? plan : null);
    }

    record Plan(Resolution source, @Nullable BlockEntity blockEntity, @Nullable TwohItemWriteTarget stack, EntityType<?> output,
            boolean living) {
        @Nullable Entity commit(ServerPlayer author, Supplier<Resolution> current, WriteRun run) {
            var level = author.serverLevel();
            if (status(author, current.get()) != Code.OK || source != HAND && !ObjectErasure.permitted(author, source)
                    || status(author, current.get()) != Code.OK) {
                return null;
            }
            var at = place(author);
            if (at == null) {
                return null;
            }
            var being = being(level);
            if (being != null) {
                return ConversionService.reshape(author, being, form(), FormAnswers.NONE.withSeconds(run.seconds()), at, run.realm())
                        .representation();
            }

            boolean hangs = HungThings.hangs(level, output);
            var entity = hangs ? hang(author, at) : FormTrials.making(author.server, form(), () -> FormBodies.make(level, output, at,
                    yaw(author), 0, body -> fits(level, body, body.getBoundingBox())));
            if (entity == null) {
                return null;
            }
            boolean committed = false;
            try {
                if (living && !(entity instanceof LivingEntity)) return null;
                var origin = entity.position();
                if (run.realm() != null) TwohSoulEnergy.markRealmBound(entity, run.realm());
                if (!hangs && !fits(level, entity, entity.getBoundingBox())
                        || !FormTrials.making(author.server, form(), () -> level.addFreshEntity(entity))
                        || !entity.isAlive() || VesselLocations.entityAt(level, VesselLocations.entity(entity)) != entity
                        || !entity.position().equals(origin) || StandProof.carriesProtected(entity)
                        || status(author, current.get()) != Code.OK
                        || !hangs && !fits(level, entity, entity.getBoundingBox())) {
                    return null;
                }
                // Leave the original and its contents in place through cancellable spawn and protection hooks.
                committed = use(author, run);
                if (!committed) return null;
                run.made(entity);
                return entity;
            } finally {
                if (!committed) {
                    entity.discard();
                }
            }
        }

        /** What it is made of goes into it: of a stack one item. */
        private boolean use(ServerPlayer author, WriteRun run) {
            if (stack == null) return source.entity() != null ? run.take(source.entity()) : run.erase(source.position());
            var all = stack.current(author, source.entity());
            var one = all.copyWithCount(1);
            if (!(source.entity() instanceof ItemEntity drop)) {
                all.shrink(1);
                run.spent(author, one);
                return true;
            }
            run.spent(drop, one);
            if (all.getCount() == 1) {
                drop.discard();
            } else {
                drop.setItem(all.copyWithCount(all.getCount() - 1));
            }
            return true;
        }

        /** What stands against it, but for the room; OK for nothing. */
        private Code status(ServerPlayer author, Resolution now) {
            if (now.code() != Code.OK) return now.code();
            var level = author.serverLevel();
            if (!OverwriteEntityCatalogue.formResult(output, level)) return Code.FORM_FORBIDDEN;
            if (stack != null && stack.current(author, now.entity()).isEmpty()) return Code.TARGET_LOST;
            if (source == HAND) return stack == null ? Code.TARGET_LOST : TwohCells.against(author, stack.snapshot());
            boolean same = source.entity() != null ? now.entity() == source.entity() && ObjectErasure.isThere(level, now.entity())
                    : now.entity() == null && source.position().equals(now.position()) && source.state() == now.state()
                            && level.getBlockEntity(source.position()) == blockEntity;
            return same ? ObjectErasure.gate(author, now) : Code.TARGET_LOST;
        }

        private Code placeStatus(ServerPlayer author) {
            var at = place(author);
            if (at == null) return Code.POSITION_UNSAFE;
            var being = being(author.serverLevel());
            return being == null ? Code.OK : TwohLivingForms.code(ConversionService.reshapeRefusal(author, being, form(), at));
        }

        /** The newest overwrite of the being that the block or the thing is. */
        private @Nullable UUID being(ServerLevel level) {
            return source == HAND ? null : ObjectErasure.being(level, source).map(RecordView::id).orElse(null);
        }

        private ConversionResult form() {
            return new ConversionResult(living ? ConversionResult.Kind.CREATURE : ConversionResult.Kind.OBJECT, EntityType.getKey(output));
        }

        /** Where it comes to stand; null where it has no room or nothing to hang on. */
        private @Nullable Vec3 place(ServerPlayer author) {
            var level = author.serverLevel();
            var wanted = wanted(author);
            // A being looks for its hold itself: its own block is in nobody's way.
            if (HungThings.hangs(level, output)) return being(level) != null || hang(author, wanted) != null ? wanted : null;
            var body = output.getDimensions().makeBoundingBox(Vec3.ZERO);
            var at = source.position() != null ? wanted : ReturnPlaces.near(level, wanted, body, output, source.entity());
            return at != null && fits(level, null, body.move(at)) ? at : null;
        }

        private Vec3 wanted(ServerPlayer author) {
            var thing = source.entity();
            if (thing != null) return thing instanceof HangingEntity hung ? Vec3.atBottomCenterOf(hung.getPos()) : thing.position();
            return source.position() != null ? Vec3.atBottomCenterOf(source.position()) : ahead(author);
        }

        /** One step in front of him, or as far as the wall there leaves room. */
        private Vec3 ahead(ServerPlayer author) {
            var look = Vec3.directionFromRotation(0, author.getYRot());
            var middle = author.position().add(0, author.getBbHeight() / 2, 0);
            var hit = author.level().clip(new ClipContext(middle, middle.add(look.scale(1 + output.getWidth())),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, author));
            return author.position().add(look.scale(Math.max(0, hit.getLocation().distanceTo(middle) - output.getWidth() / 2)));
        }

        /** What is made of a thing looks where that did, everything else at him. */
        private float yaw(ServerPlayer author) {
            return source.entity() == null || source.entity() instanceof ItemEntity ? author.getDirection().getOpposite().toYRot()
                    : source.entity().getYRot();
        }

        private @Nullable HangingEntity hang(ServerPlayer author, Vec3 at) {
            var facing = source.entity() instanceof HangingEntity hung ? hung.getDirection() : Direction.fromYRot(yaw(author));
            // A block leaves its own cell to it and no other.
            boolean fromBlock = source.position() != null;
            return HungThings.hang(author.serverLevel(), output, BlockPos.containing(at), facing, fromBlock ? 0 : HungThings.REACH_BLOCKS,
                    new HungThings.Gone(fromBlock ? Set.of(source.position()) : Set.of(), source.entity()));
        }

        /** Whether it has room in the world as that is without what it is made of. */
        private boolean fits(ServerLevel level, @Nullable Entity body, AABB bounds) {
            if (!level.getWorldBorder().isWithinBounds(bounds) || bounds.minY < level.getMinBuildHeight()
                    || bounds.maxY > level.getMaxBuildHeight() || !level.getEntities(body, bounds,
                            EntitySelector.CAN_BE_COLLIDED_WITH.and(other -> other != source.entity())).isEmpty()) {
                return false;
            }
            var blocks = new BlockCollisions<BlockPos>(level, body, bounds, false, (pos, shape) -> pos);
            while (blocks.hasNext()) {
                if (!blocks.next().equals(source.position())) {
                    return false;
                }
            }
            return true;
        }
    }
}
