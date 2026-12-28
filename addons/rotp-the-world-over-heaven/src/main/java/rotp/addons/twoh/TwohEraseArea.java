package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.Check;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.OverwriteProvider.Choice;
import rotp.core.powersystem.standpower.entity.StandEntity;

import static rotp.addons.twoh.net.OverwriteWire.MAX_MARKS;

/** Erasing around a chosen target: creatures, drops and projectiles, each at its own price and behind its own gate. */
final class TwohEraseArea {
    private static final int NAMED = 16;

    private TwohEraseArea() {}

    record Plan(Check check, List<Bound> targets, List<Entity> bodies) {
        private Plan(Code refusal) {
            this(new Check(refusal, 0), List.of(), List.of());
        }

        /** The order each of them is erased with. */
        TwohOverwriteOrder single(TwohOverwriteOrder order) {
            return new TwohOverwriteOrder(order.id(), order.mode(), order.magnitude(), "", order.option(),
                    order.permanent(), null);
        }

        /** Whom the area takes, for the page: one entry per name, with how many bear it. */
        OverwriteQuotes.Detail detail() {
            var counts = new LinkedHashMap<String, Integer>();
            bodies.stream().sorted(Comparator.comparing(body -> !(body instanceof LivingEntity)))
                    .forEach(body -> counts.merge(name(body), 1, Integer::sum));
            var names = counts.entrySet().stream().limit(NAMED).map(entry -> new Choice(entry.getKey(),
                    new Label(entry.getKey(), List.of(entry.getValue().toString())))).toList();
            int unnamed = counts.values().stream().skip(NAMED).mapToInt(Integer::intValue).sum();
            var more = unnamed == 0 ? List.<Choice>of() : List.of(new Choice("more",
                    new Label("gui.rotp_twoh.page.erase.more", List.of(Integer.toString(unnamed)))));
            return new OverwriteQuotes.Detail(null, 0, bodies.size(), Map.of(), null, Map.of("taken", names, "more", more));
        }

        private static String name(Entity body) {
            if (body.hasCustomName() || body instanceof ServerPlayer) return body.getName().getString(64);
            return body instanceof ItemEntity drop ? drop.getItem().getDescriptionId() : body.getType().getDescriptionId();
        }
    }

    static boolean asked(@Nullable OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        return definition != null && definition.handler() == Handler.ERASE && radius(order.shape()) > 0;
    }

    private static int radius(String shape) {
        return switch (shape) {
            case "sphere4" -> 4;
            case "sphere8" -> 8;
            default -> 0;
        };
    }

    static Plan plan(ServerPlayer player, @Nullable StandEntity stand, Bound around, TwohOverwriteOrder order) {
        var definition = order.definition();
        if (definition == null || order.record() != null
                || around.kind() != TargetKind.CROSSHAIR && around.kind() != TargetKind.MARK
                || !definition.acceptsParameters(order.magnitude(), order.option(), order.shape())) {
            return new Plan(Code.WRONG_TARGET);
        }
        int radius = radius(order.shape());
        var limits = TwohCorpseLimits.limitsFor(player, definition);
        if (limits.number("max_radius", radius) < radius) return new Plan(Code.CORPSE_PART_REQUIRED);
        AABB chosen;
        if (around.object() != null) {
            var object = TwohOverwritePlans.objectTarget(player, stand, around);
            if (object.code() != Code.OK) return new Plan(object.code());
            chosen = object.entity() != null ? object.entity().getBoundingBox() : new AABB(object.position());
        } else {
            var living = TwohOverwriteSession.living(player, around);
            if (living == null || around.inContact() && !OverwriteMarks.hasMark(player, living)
                    && (stand == null || !TwohOverwriteSession.inReach(player, stand, living))) {
                return new Plan(Code.TARGET_LOST);
            }
            if (around.kind() == TargetKind.MARK) {
                var near = OverwriteMarks.pageReach(player, living);
                if (near != Code.OK) return new Plan(near);
            }
            double distance = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
            if (distance > 0 && living.distanceToSqr(player) > distance * distance) return new Plan(Code.OUT_OF_REACH);
            chosen = living.getBoundingBox();
        }

        Vec3 centre = chosen.getCenter();
        var level = player.serverLevel();
        var found = level.getEntities(player, AABB.ofSize(centre, 2 * radius, 2 * radius, 2 * radius),
                entity -> takes(level, entity) && entity.getBoundingBox().distanceToSqr(centre) <= radius * radius);
        found.sort(Comparator.comparingDouble(entity -> entity.getBoundingBox().distanceToSqr(centre)));
        double most = Math.min(MAX_MARKS, limits.number("max_targets", MAX_MARKS));
        var targets = new ArrayList<Bound>();
        var bodies = new ArrayList<Entity>();
        var single = new Plan(Code.OK).single(order);
        Code refusal = null;
        long price = 0;
        for (Entity entity : found) {
            if (targets.size() >= most) break;
            var bound = bound(entity);
            // A player, a boss or a protected body that its own rule keeps is left where it stands.
            var check = TwohOverwriteChecks.check(player, bound, single);
            if (check.code() == Code.OK) {
                targets.add(bound);
                bodies.add(entity);
                price += Math.min(Long.MAX_VALUE - price, check.cost());
            } else if (refusal == null) {
                refusal = check.code();
            }
        }
        return targets.isEmpty() ? new Plan(refusal == null ? Code.AREA_EMPTY : refusal)
                : new Plan(new Check(Code.OK, price), targets, bodies);
    }

    /** A being that was turned into an item or a projectile is none of the things around. */
    private static boolean takes(ServerLevel level, Entity entity) {
        return entity.isAlive() && !entity.isSpectator() && !(entity instanceof StandEntity)
                && (entity instanceof Mob || entity instanceof ServerPlayer
                        || (entity instanceof ItemEntity || entity instanceof Projectile)
                                && !ConversionService.holds(level, entity));
    }

    private static Bound bound(Entity entity) {
        if (entity instanceof LivingEntity) return new Bound(TargetKind.CROSSHAIR, entity.getUUID(), false);
        var selection = new OverwriteReach.Target(CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                null, null, entity.getUUID(), entity.position(), 0);
        return new Bound(TargetKind.CROSSHAIR, entity.getUUID(), false,
                new OverwriteTargetLock(entity.level().dimension(), selection, null), true);
    }
}
