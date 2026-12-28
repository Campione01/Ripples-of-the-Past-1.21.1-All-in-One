package rotp.addons.twoh;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Route;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Resolves the server's page and fist locks. Only providers may add participants without a player selection. */
final class ExternalOverwriteTargets {
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));

    private ExternalOverwriteTargets() {}

    /** {@code placed}: chosen when the write was begun, so what he looks at now no longer matters. */
    record Selection(Code code, SubjectRef subject, Route route, @Nullable Entity entity,
                     @Nullable TwohItemWriteTarget stack, boolean placed) {
        private Selection(SubjectRef subject, Route route, @Nullable Entity entity) {
            this(Code.OK, subject, route, entity, null, false);
        }

        private static Selection refused(Code code) {
            return new Selection(code, null, null, null, null, false);
        }

        @Nullable LivingEntity living() {
            return entity instanceof LivingEntity body && subject.kind() != Kind.HELD_ITEM ? body : null;
        }
    }

    static Selection resolve(ServerPlayer writer, StandEntity stand, Bound bound, TargetMode mode) {
        if (bound.worldEffect() != null || bound.worldRestore() != null || bound.areaOrigin()) {
            return Selection.refused(Code.WRONG_TARGET);
        }
        var dimension = writer.level().dimension().location();
        return switch (bound.kind()) {
            case WORLD -> mode != TargetMode.WORLD ? Selection.refused(Code.WRONG_TARGET)
                    : new Selection(Code.OK, new SubjectRef.Area(dimension, bound.block(writer), Optional.empty()),
                            Route.WORLD, null, null, bound.place() != null);
            case SELF -> new Selection(Code.OK, new SubjectRef.Entity(Kind.SELF, dimension, writer.getUUID()), Route.SELF,
                    writer, null, bound.place() != null);
            case HELD_MAIN, HELD_OFF -> item(writer, bound.kind(), writer, Route.HAND);
            case STAND -> stand(writer, stand, bound);
            case MARK, CROSSHAIR -> bound.object() == null ? living(writer, stand, bound) : object(writer, stand, bound);
            default -> Selection.refused(Code.WRONG_TARGET);
        };
    }

    private static Selection living(ServerPlayer writer, StandEntity stand, Bound bound) {
        var target = TwohOverwriteSession.living(writer, bound);
        if (target == null || target == writer || target instanceof StandEntity) return Selection.refused(Code.TARGET_LOST);
        if (target.getType().is(IMMUNE)) return Selection.refused(Code.IMMUNE);
        if (!OverwriteMarks.canContact(writer, target)) return Selection.refused(Code.TARGET_LOST);
        if (bound.inContact()) {
            if (!TwohOverwriteSession.inReach(writer, stand, target)) return Selection.refused(Code.OUT_OF_REACH);
        } else {
            var near = bound.kind() == TargetKind.MARK ? OverwriteMarks.pageReach(writer, target) : Code.TARGET_LOST;
            if (near != Code.OK) return Selection.refused(near);
        }
        if (tooFar(writer, target)) return Selection.refused(Code.OUT_OF_REACH);
        var kind = target instanceof Player ? Kind.PLAYER : Kind.MOB;
        var ref = new SubjectRef.Entity(kind, target.level().dimension().location(), target.getUUID());
        return new Selection(ref, bound.inContact() ? Route.CONTACT : Route.MARK, target);
    }

    private static boolean tooFar(ServerPlayer writer, LivingEntity target) {
        double range = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
        return range > 0 && target.distanceToSqr(writer) > range * range;
    }

    private static Selection stand(ServerPlayer writer, StandEntity stand, Bound bound) {
        if (!TwohConfig.allowStandOverwrite()) return Selection.refused(Code.DISABLED);
        if (bound.standKey() == null) return Selection.refused(Code.WRONG_TARGET);
        var target = TwohOverwritePlans.resolveStand(writer, bound);
        if (target == null) return Selection.refused(Code.TARGET_LOST);
        var body = target.power().getSummonedStandEntity();
        if (body == null || !body.isAlive() || body.level() != writer.level() || body.getUser() != target.user()) {
            return Selection.refused(Code.TARGET_LOST);
        }
        if (body.getType().is(IMMUNE)) return Selection.refused(Code.IMMUNE);
        if (tooFar(writer, target.user()) || (bound.inContact() ? !TwohOverwriteSession.inReach(writer, stand, body)
                : TwohOverwritePlans.standReach(writer, target) != Code.OK)) {
            return Selection.refused(Code.OUT_OF_REACH);
        }
        return new Selection(Code.OK, standRef(target, body), bound.inContact() ? Route.CONTACT : Route.STAND, target.user(),
                null, bound.place() != null);
    }

    private static SubjectRef.Stand standRef(StandOverwrites.Target target, StandEntity body) {
        return new SubjectRef.Stand(target.user().level().dimension().location(), target.user().getUUID(),
                target.key().standId(), OptionalInt.of(target.power().getSlot()), Optional.of(body.getUUID()), Optional.empty());
    }

    private static Selection object(ServerPlayer writer, StandEntity stand, Bound bound) {
        if (bound.kind() != TargetKind.CROSSHAIR) return Selection.refused(Code.WRONG_TARGET);
        if (!bound.object().initialHitInReach(TwohOverwritePlans.objectReach())) return Selection.refused(Code.OUT_OF_REACH);
        var lock = TwohOverwritePlans.objectTarget(writer, stand, bound);
        if (lock.code() != Code.OK) return Selection.refused(lock.code());
        Entity target = lock.entity();
        if (target == null) return Selection.refused(Code.WRONG_TARGET);
        if (target instanceof ItemEntity) return item(writer, bound.kind(), target, Route.CROSSHAIR);
        var ref = new SubjectRef.Entity(target instanceof Projectile ? Kind.PROJECTILE : Kind.OBJECT,
                target.level().dimension().location(), target.getUUID());
        return new Selection(ref, Route.CROSSHAIR, target);
    }

    private static Selection item(ServerPlayer writer, TargetKind kind, Entity entity, Route route) {
        var stack = TwohItemWriteTarget.capture(writer, kind, entity);
        if (stack == null) return Selection.refused(Code.TARGET_LOST);
        String location = switch (kind) {
            case HELD_MAIN -> "mainhand";
            case HELD_OFF -> "offhand";
            default -> "drop";
        };
        var ref = new SubjectRef.Item(entity instanceof ItemEntity ? Kind.ITEM_ENTITY : Kind.HELD_ITEM,
                stack.dimension().location(), entity.getUUID(), location,
                BuiltInRegistries.ITEM.getKey(stack.reference().getItem()), Optional.empty());
        return new Selection(Code.OK, ref, route, entity, stack, false);
    }

    static @Nullable Entity entity(ServerPlayer writer, SubjectRef subject) {
        UUID id = switch (subject) {
            case SubjectRef.Entity body -> body.entityId();
            case SubjectRef.Item item -> item.holder();
            case SubjectRef.Stand stand -> stand.userId();
            case SubjectRef.Area ignored -> null;
        };
        return id == null ? null : writer.getUUID().equals(id) ? writer : writer.serverLevel().getEntity(id);
    }

    /** Check the actual owner as well as the subject kind, including secondary participants. */
    static Code permission(ServerPlayer writer, OverwriteOperationDefinition definition, OverwriteAvailability.Rules rules,
            SubjectRef subject, @Nullable Entity entity, Intent intent) {
        if (!writer.level().dimension().location().equals(subject.dimension())) return Code.TARGET_LOST;
        if (subject instanceof SubjectRef.Area area) {
            return allowedPoint(writer, area.origin()) ? Code.OK : Code.POSITION_UNSAFE;
        }
        if (entity == null) return subject.kind() == Kind.PLAYER ? Code.OFFLINE : Code.TARGET_LOST;
        if (!entity.isAlive() || entity.level() != writer.level() || entity != writer && entity.isSpectator()) {
            return Code.TARGET_LOST;
        }
        if (entity.getType().is(IMMUNE)) return Code.IMMUNE;
        if (HostileWrites.hasWholeCorpse(writer, entity)) return Code.PROTECTED;
        Code permitted = OverwriteAvailability.externalSubject(definition, rules, Target.valueOf(subject.kind().name()),
                entity instanceof Player, entity == writer, HostileWrites.reaches(writer, entity), intent);
        if (permitted != Code.OK) return permitted;
        return switch (subject) {
            case SubjectRef.Stand ref -> checkStand(ref, entity);
            case SubjectRef.Item ref -> checkItem(ref, entity, definition);
            case SubjectRef.Entity ref -> checkEntity(ref, writer, entity);
            case SubjectRef.Area ignored -> Code.WRONG_TARGET;
        };
    }

    private static Code checkStand(SubjectRef.Stand ref, Entity entity) {
        if (!TwohConfig.allowStandOverwrite()) return Code.DISABLED;
        if (!(entity instanceof LivingEntity user)) return Code.WRONG_TARGET;
        var target = StandOverwrites.target(user, ref.standId());
        if (target == null || ref.slot().orElse(target.power().getSlot()) != target.power().getSlot()) {
            return Code.TARGET_LOST;
        }
        var body = target.power().getSummonedStandEntity();
        if (ref.manifestation().isPresent() && (body == null || !body.isAlive() || body.level() != entity.level()
                || body.getUser() != entity || !ref.manifestation().get().equals(body.getUUID()))) {
            return Code.TARGET_LOST;
        }
        return body != null && body.getType().is(IMMUNE) ? Code.IMMUNE : Code.OK;
    }

    private static Code checkItem(SubjectRef.Item ref, Entity entity, OverwriteOperationDefinition definition) {
        ItemStack stack;
        if (ref.kind() == Kind.ITEM_ENTITY) {
            if (!(entity instanceof ItemEntity drop)) return Code.WRONG_TARGET;
            stack = drop.getItem();
        } else {
            if (!(entity instanceof LivingEntity holder)) return Code.WRONG_TARGET;
            stack = switch (ref.location()) {
                case "mainhand", "main_hand" -> holder.getMainHandItem();
                case "offhand", "off_hand" -> holder.getOffhandItem();
                // A provider-owned slot must be checked by its native handler. Never scan for another matching stack.
                default -> null;
            };
        }
        if (stack == null) return Code.OK;
        if (stack.isEmpty() || !ref.itemId().equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return Code.TARGET_LOST;
        if (StandProof.protects(stack)) return Code.SPECIAL;
        if (ref.kind() == Kind.HELD_ITEM
                && !OverwriteAvailability.acceptsHeldItem(definition.id(), ref.itemId(), stack.getCount())) {
            return Code.WRONG_TARGET;
        }
        return Code.OK;
    }

    private static Code checkEntity(SubjectRef.Entity ref, ServerPlayer writer, Entity entity) {
        boolean matches = switch (ref.kind()) {
            case SELF -> entity == writer;
            case PLAYER -> entity instanceof ServerPlayer;
            case MOB -> entity instanceof LivingEntity && !(entity instanceof Player) && !(entity instanceof StandEntity);
            case ITEM_ENTITY -> entity instanceof ItemEntity;
            case PROJECTILE -> entity instanceof Projectile;
            case OBJECT -> !(entity instanceof ItemEntity || entity instanceof Projectile || entity instanceof Player
                    || entity instanceof StandEntity) && OverwriteReach.isObject(entity);
            default -> false;
        };
        if (!matches) return Code.WRONG_TARGET;
        return !(entity instanceof LivingEntity) && StandProof.carriesProtected(entity) ? Code.SPECIAL : Code.OK;
    }

    /** No network-supplied UUID, slot or position by itself grants access to a related subject. */
    static Code related(ServerPlayer writer, StandEntity stand, Selection primary, WriteRequest.Parameters params,
            OverwriteOperationDefinition definition, OverwriteAvailability.Rules rules, Intent intent) {
        for (var input : params.inputs().values()) {
            if (!(input instanceof WriteRequest.Related related) || primary.subject().equals(related.subject())) continue;
            SubjectRef ref = related.subject();
            Entity target = entity(writer, ref);
            Code permission = permission(writer, definition, rules, ref, target, intent);
            if (permission != Code.OK) return permission;
            boolean authorized = switch (ref) {
                case SubjectRef.Area area -> area.field().isEmpty()
                        && (primary.placed() || selectedPoint(writer, stand, area.origin()));
                case SubjectRef.Stand other -> selectedStand(writer, other);
                case SubjectRef.Item item -> item.nativeId().isEmpty() && (item.kind() == Kind.HELD_ITEM
                        ? target == writer && (item.location().equals("mainhand") || item.location().equals("offhand"))
                        : item.location().equals("drop") && (primary.placed() || selectedObject(writer, stand, target)));
                case SubjectRef.Entity body -> switch (body.kind()) {
                    case SELF -> target == writer;
                    case PLAYER, MOB -> target instanceof LivingEntity living && OverwriteMarks.hasMark(writer, living)
                            && !tooFar(writer, living);
                    default -> primary.placed() || selectedObject(writer, stand, target);
                };
            };
            if (!authorized) return Code.NO_PERMISSION;
        }
        return Code.OK;
    }

    private static boolean selectedStand(ServerPlayer writer, SubjectRef.Stand other) {
        var target = TwohOverwritePlans.markedStand(writer, new StandOverwriteMarks.Key(other.userId(), other.standId()));
        if (target == null || tooFar(writer, target.user())) return false;
        var body = target.power().getSummonedStandEntity();
        return body != null && standRef(target, body).equals(other);
    }

    private static boolean selectedObject(ServerPlayer writer, StandEntity stand, @Nullable Entity target) {
        var lock = OverwriteTargetLock.capture(writer.serverLevel(), writer, stand);
        double reach = TwohOverwritePlans.objectReach();
        if (lock == null || target == null || !lock.initialHitInReach(reach)) return false;
        var resolved = lock.revalidate(writer.serverLevel(), stand, TargetKind.CROSSHAIR, reach);
        return resolved.code() == Code.OK && resolved.entity() == target;
    }

    private static boolean selectedPoint(ServerPlayer writer, StandEntity stand, BlockPos point) {
        if (writer.blockPosition().equals(point)) return true;
        var lock = OverwriteTargetLock.capture(writer.serverLevel(), writer, stand);
        if (lock == null || !lock.initialHitInReach(TwohOverwritePlans.objectReach())) return false;
        var kind = point.equals(lock.front()) ? TargetKind.CROSSHAIR_FRONT : TargetKind.CROSSHAIR;
        var resolved = lock.revalidate(writer.serverLevel(), stand, kind, TwohOverwritePlans.objectReach());
        return resolved.code() == Code.OK && point.equals(resolved.position());
    }

    private static boolean allowedPoint(ServerPlayer writer, BlockPos point) {
        var level = writer.serverLevel();
        return !level.isOutsideBuildHeight(point) && level.getWorldBorder().isWithinBounds(point) && level.hasChunkAt(point);
    }
}
