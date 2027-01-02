package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.id;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twentiethcenturyboy.ConductionZoneData.Zone;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.powersystem.PowerClass;

/** A world write intercepts energy at the affected block or body, including blasts from outside. */
@EventBusSubscriber(modid = TwentiethCenturyBoyAddon.MOD_ID)
final class ConductionZone implements OverwriteProvider {
    static final ResourceLocation HANDLER = id("ground_conduction_zone");
    static final ResourceLocation OPERATION = id("sbr/ground_conduction_zone");
    static final int MAX_RADIUS = 12;
    private static final ResourceLocation HEAD = ResourceLocation.parse("rotp_d4c:saint_corpse_head");
    private static final ResourceLocation SPINE = ResourceLocation.parse("rotp_d4c:saint_corpse_spine");
    private static final OperationSchema SCHEMA = new OperationSchema(OPERATION, 1, OperationSchema.Kind.STATE,
            Map.of("ground", mode(OperationSchema.Intent.BENEFICIAL), "reflect", mode(OperationSchema.Intent.HOSTILE)));

    private static OperationSchema.Mode mode(OperationSchema.Intent intent) {
        return new OperationSchema.Mode(Set.of(SubjectRef.Kind.AREA), intent, OperationSchema.SelfAccess.DIRECT,
                Optional.empty(), Set.of(), Map.of());
    }

    @Override
    public List<OperationSchema> schema() {
        return List.of(SCHEMA);
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        ServerLevel level = request.level();
        if (!OPERATION.equals(request.operationId()) || !HANDLER.equals(request.handlerId())
                || request.route() != WriteRequest.Route.WORLD || !(request.target() instanceof SubjectRef.Area area)
                || !SCHEMA.accepts(area.kind(), request.parameters())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (!request.writer().isAlive() || request.writer().level() != level
                || !area.dimension().equals(level.dimension().location())) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        if (!level.isInWorldBounds(area.origin()) || !level.getWorldBorder().isWithinBounds(area.origin())
                || !level.hasChunkAt(area.origin())) {
            return new Refusal(Refusal.Code.POSITION_UNSAFE);
        }
        var tier = request.tier();
        String option = request.parameters().option();
        if (!tier.allows(option)) {
            return new Refusal(Refusal.Code.PART_REQUIRED);
        }
        int range = tier.unrestricted() || tier.heldParts().contains(HEAD) ? MAX_RADIUS : 8;
        int lifetime = tier.unrestricted() || tier.heldParts().contains(SPINE) && tier.heldParts().size() >= 3
                ? 2400 : 900;
        int radius = Math.min(range, (int) tier.number("radius", range));
        int duration = Math.min(lifetime, (int) tier.number("duration_ticks", lifetime));
        if (radius < 1 || duration < 1) {
            return new Refusal(Refusal.Code.LIMIT_REACHED);
        }
        Zone current = at(level, area.origin());
        String generation = current == null ? "empty" : current.recordId().toString();
        var participant = new WritePlan.Participant(area, HANDLER, generation, OptionalLong.empty());
        var price = new PriceTerms(option, 1, 1, Map.of(), SCHEMA.modes().get(option).intent());
        CompoundTag details = new CompoundTag();
        details.putUUID("Author", request.writer().getUUID());
        details.putInt("Radius", radius);
        return new WritePlan.Ready(request.parameters(), duration, price, List.of(participant),
                Optional.empty(), Optional.empty(), details);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready selected) {
        WriteRequest request = context.request();
        WritePlan fresh = plan(request);
        if (fresh instanceof Refusal refusal) {
            return refusal;
        }
        if (!selected.equals(fresh) || context.realmSession().isPresent()) {
            return new Refusal(Refusal.Code.CONFLICT);
        }
        long end = Math.min(context.expiresAt().orElse(Long.MAX_VALUE), context.gameTime() + selected.durationTicks());
        if (end <= context.gameTime()) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        var area = (SubjectRef.Area) request.target();
        var zone = new Zone(context.recordId(), request.writer().getUUID(), area.dimension(), area.origin(),
                selected.effective().option(), selected.nativePlan().getInt("Radius"), context.gameTime(), end);
        var receipt = new Receipt(SCHEMA.receiptVersion(), zone.save());
        return ConductionZoneData.add(request.server(), zone) ? receipt : new Refusal(Refusal.Code.ALREADY_EXISTS);
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return checkRecord(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return checkRecord(context, receipt, false);
    }

    private static RestoreOutcome checkRecord(RestoreContext context, Receipt receipt, boolean undo) {
        if (receipt.version() != SCHEMA.receiptVersion()) {
            return RestoreOutcome.UNAVAILABLE;
        }
        Zone expected = Zone.read(receipt.data());
        if (expected == null || !HANDLER.equals(context.handlerId()) || !OPERATION.equals(context.operationId())
                || !expected.recordId().equals(context.recordId()) || !expected.author().equals(context.authorId())
                || !expected.mode().equals(context.effective().option()) || context.participants().size() != 1
                || !HANDLER.equals(context.participants().getFirst().conflictKey())
                || !(context.participants().getFirst().subject() instanceof SubjectRef.Area area)
                || !area.dimension().equals(expected.dimension()) || !area.origin().equals(expected.origin())) {
            return RestoreOutcome.CONFLICT;
        }
        var data = ConductionZoneData.existing(context.server());
        Zone live = data == null ? null : data.get(context.recordId());
        if (live == null) {
            return RestoreOutcome.FINISHED;
        }
        if (!live.equals(expected)) {
            return RestoreOutcome.CONFLICT;
        }
        boolean expired = context.gameTime() >= live.expiresAt();
        if (!undo && !expired) {
            return RestoreOutcome.ACTIVE;
        }
        data.remove(live);
        return expired ? RestoreOutcome.FINISHED : RestoreOutcome.RESTORED;
    }

    @SubscribeEvent
    public static void expire(ServerTickEvent.Post event) {
        var server = event.getServer();
        var data = ConductionZoneData.existing(server);
        if (data != null) {
            // Finish iteration before invoking a host that can reenter the provider.
            for (UUID record : data.expire(server.overworld().getGameTime())) {
                OverwriteLifecycle.complete(server, HANDLER, record);
            }
        }
    }

    @Nullable
    private static Zone at(ServerLevel level, BlockPos point) {
        var data = ConductionZoneData.existing(level.getServer());
        return data == null ? null : data.at(level.dimension().location(), point,
                level.getServer().overworld().getGameTime());
    }

    static String modeAt(ServerLevel level, Vec3 point) {
        Zone zone = at(level, BlockPos.containing(point));
        return zone == null ? "" : zone.mode();
    }

    private static boolean pierces(DamageSource source) {
        return source.is(EnergyRedirection.PIERCING) || EnergyRedirection.infiniteNail(source.getDirectEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void detonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var data = ConductionZoneData.existing(level.getServer());
        Explosion explosion = event.getExplosion();
        if (data == null || data.isEmpty() || pierces(explosion.damageSource)
                || EnergyRedirection.infiniteNail(explosion.getDirectSourceEntity())) {
            return;
        }
        ResourceLocation dimension = level.dimension().location();
        long now = level.getServer().overworld().getGameTime();
        event.getAffectedBlocks().removeIf(pos -> data.at(dimension, pos, now) != null);
        // Vanilla uses this list for both damage and vertical launch. Intercept both exactly once.
        for (var iterator = event.getAffectedEntities().iterator(); iterator.hasNext();) {
            Entity entity = iterator.next();
            Zone zone = data.at(dimension, entity.blockPosition(), now);
            if (zone == null || EnergyRedirection.infiniteNail(entity)) {
                continue;
            }
            iterator.remove();
            if (zone.mode().equals("reflect") && entity instanceof LivingEntity target
                    && !target.ignoreExplosion(explosion) && explosion.radius() > 0) {
                Vec3 center = explosion.center();
                double exposure = 1 - target.position().distanceTo(center) / (2 * explosion.radius());
                if (exposure > 0) {
                    double force = exposure * Explosion.getSeenPercent(center, target)
                            * explosion.damageCalculator.getKnockbackMultiplier(target)
                            * (1 - target.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE));
                    reflect(level, zone, center, target, force);
                }
            }
        }
    }

    // Some attacks deal explosion damage directly without running Explosion.explode().
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void damage(LivingIncomingDamageEvent event) {
        LivingEntity target = event.getEntity();
        DamageSource source = event.getSource();
        if (!(target.level() instanceof ServerLevel level) || !source.is(DamageTypeTags.IS_EXPLOSION)
                || pierces(source)) {
            return;
        }
        Zone zone = at(level, target.blockPosition());
        if (zone != null) {
            event.setCanceled(true);
            if (zone.mode().equals("reflect")) {
                Vec3 from = source.getSourcePosition();
                reflect(level, zone, from == null ? zone.origin().getCenter() : from, target, 0.6);
            }
        }
    }

    // Called once at the suit's impact, never by the later cosmetic ripples.
    static void redirect(ServerLevel level, LivingEntity wearer, boolean heavy) {
        Zone zone = at(level, wearer.blockPosition());
        if (zone == null || !zone.mode().equals("reflect") || StoppedTime.holds(wearer)) {
            return;
        }
        Vec3 from = wearer.position();
        AABB bounds = new AABB(zone.origin()).inflate(zone.radius());
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, bounds)) {
            if (target != wearer && at(level, target.blockPosition()) == zone) {
                double distance = target.position().distanceTo(from);
                double force = (heavy ? 0.8 : 0.4) * (1 - distance / (zone.radius() + 1))
                        * (1 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
                reflect(level, zone, from, target, force);
            }
        }
    }

    private static void reflect(ServerLevel level, Zone zone, Vec3 from, LivingEntity target, double force) {
        Vec3 outward = target.position().subtract(from).multiply(1, 0, 1);
        if (!(force > 0) || !Double.isFinite(force) || outward.lengthSqr() < 1.0E-8
                || !target.isAlive() || target.isSpectator() || TwentiethCenturyBoyAddon.defending(target)
                || !TwentiethCenturyBoyAddon.supported(target)) {
            return;
        }
        Player author = level.getServer().getPlayerList().getPlayer(zone.author());
        if (target instanceof Player player && (player.isCreative() || author == null
                || !level.getServer().isPvpAllowed() || !author.canHarmPlayer(player))) {
            return;
        }
        if (!PowerEffectImmunity.isImmune(target, author, PowerClass.STAND, OPERATION,
                PowerEffectImmunity.Kind.DISPLACEMENT)) {
            target.push(outward.normalize().scale(force));
            target.hurtMarked = true;
        }
    }
}
