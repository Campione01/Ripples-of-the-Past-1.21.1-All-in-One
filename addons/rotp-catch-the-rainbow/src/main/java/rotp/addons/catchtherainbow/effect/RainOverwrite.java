package rotp.addons.catchtherainbow.effect;

import static rotp.addons.catchtherainbow.CatchTheRainbowAddon.*;
import static rotp.core.api.overwrite.OperationSchema.Intent.*;
import static rotp.core.api.overwrite.OperationSchema.Kind.*;
import static rotp.core.api.overwrite.OperationSchema.SelfAccess.*;
import static rotp.core.api.overwrite.SubjectRef.Kind.*;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import rotp.core.api.overwrite.*;
import rotp.core.api.stand.StandSlots;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Native rain operations. The host owns authorization, tier resolution, pricing and the ledger. */
@EventBusSubscriber(modid = MOD_ID)
public final class RainOverwrite implements OverwriteProvider {
    public static final ResourceLocation HANDLER = id("rain");
    private static final ResourceLocation BARRIER = id("sbr/rain_shield");
    private static final ResourceLocation REFLECT = id("sbr/rain_reflect");
    static final ResourceLocation LINK = id("sbr/rain_link");
    static final ResourceLocation CAP = id("sbr/rain_damage_cap");
    private static final ResourceLocation COOLDOWN = id("sbr/rain_prison_cooldown");

    static final String SHIELD_REMOVED = "rotp_ctr:shield_removed";
    private static final String FLIGHT = "rotp_ctr:reflected";
    private static final String TIMER = "rotp_ctr:cooldown_write";

    private static final Set<SubjectRef.Kind> PRISONERS = Set.of(SELF, PLAYER, MOB, STAND);
    private static final Map<String, OperationSchema.Field> CASTER = Map.of("caster",
            new OperationSchema.Field(OperationSchema.InputKind.CHOICE, false, Optional.empty(), Set.of()));
    private static final Map<ResourceLocation, OperationSchema> SCHEMAS = Map.of(
            BARRIER, new OperationSchema(BARRIER, 1, STATE, Map.of(
                    "raise", mode(Set.of(SELF, PLAYER, MOB), BENEFICIAL, DIRECT,
                            new OperationSchema.Magnitude(1, 200, 1, "ticks"), Map.of()),
                    "lower", mode(Set.of(SELF, PLAYER, MOB), HOSTILE, DIRECT, null, Map.of()))),
            REFLECT, OperationSchema.simple(REFLECT, EVENT, PROJECTILE, BENEFICIAL),
            LINK, new OperationSchema(LINK, 1, EVENT, Map.of(
                    "single", mode(PRISONERS, HOSTILE, DIRECT, ticks(200), CASTER),
                    "group", mode(PRISONERS, BENEFICIAL, DIRECT, null, CASTER))),
            CAP, new OperationSchema(CAP, 1, STATE, Map.of("", mode(PRISONERS, BENEFICIAL, DIRECT,
                    new OperationSchema.Magnitude(0, 4, 0.25, "health"), CASTER))),
            COOLDOWN, new OperationSchema(COOLDOWN, 1, EVENT, Map.of("", mode(Set.of(SELF, PLAYER),
                    HOSTILE, DIRECT, ticks(60), Map.of()))));

    private static OperationSchema.Magnitude ticks(int max) {
        return new OperationSchema.Magnitude(0, max, 1, "ticks");
    }

    private static OperationSchema.Mode mode(Set<SubjectRef.Kind> targets, OperationSchema.Intent intent,
            OperationSchema.SelfAccess access, OperationSchema.Magnitude amount, Map<String, OperationSchema.Field> fields) {
        return new OperationSchema.Mode(targets, intent, access, Optional.ofNullable(amount), Set.of(), fields);
    }

    @Override public Collection<OperationSchema> schema() {
        return SCHEMAS.values();
    }

    static String removedKey(StandPower power) {
        return "rotp_ctr:removed/" + power.getUser().getUUID() + "/" + power.getSlot();
    }

    static Entity resolve(ServerLevel level, SubjectRef subject) {
        if (!level.dimension().location().equals(subject.dimension())) return null;
        if (subject instanceof SubjectRef.Stand ref) {
            Entity body = ref.manifestation().map(level::getEntity).orElse(null);
            return body instanceof StandEntity stand && stand.getUser() != null
                    && ref.userId().equals(stand.getUser().getUUID()) && ref.standId().equals(stand.getStandType())
                    && ref.slot().orElse(stand.getStandSlot()) == stand.getStandSlot()
                    && stand.getUserPower() != null && stand.getUserPower().getSummonedStandEntity() == stand ? body : null;
        }
        if (!(subject instanceof SubjectRef.Entity ref)) return null;
        Entity body = level.getEntity(ref.entityId());
        return switch (ref.kind()) {
            case SELF, PLAYER -> body instanceof ServerPlayer ? body : null;
            case MOB -> body instanceof LivingEntity && !(body instanceof ServerPlayer || body instanceof StandEntity)
                    ? body : null;
            case PROJECTILE -> body instanceof Projectile ? body : null;
            default -> null;
        };
    }

    static WritePlan.Ready ready(WriteRequest request, long duration,
            List<WritePlan.Participant> members, CompoundTag data) {
        var intent = SCHEMAS.get(request.operationId()).modes().get(request.parameters().option()).intent();
        data.putUUID("Writer", request.writer().getUUID());
        data.putString("Op", request.operationId().toString());
        return new WritePlan.Ready(request.parameters(), duration,
                new PriceTerms(request.parameters().option(), members.size(), 1, Map.of(), intent),
                members, Optional.empty(), Optional.empty(), data);
    }

    private static WritePlan.Ready one(WriteRequest request, long duration,
            String generation, CompoundTag data) {
        var member = new WritePlan.Participant(request.target(), request.operationId(), generation, OptionalLong.empty());
        return ready(request, duration, List.of(member), data);
    }

    @Override
    public List<Choice> choices(WriteRequest request, String field) {
        if (!"caster".equals(field) || !HANDLER.equals(request.handlerId())
                || !(LINK.equals(request.operationId()) || CAP.equals(request.operationId()))) return List.of();
        Entity target = resolve(request.level(), request.target());
        return target instanceof LivingEntity living ? PrisonWrites.casters(living) : List.of();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        var op = request.operationId();
        var schema = SCHEMAS.get(op);
        var params = request.parameters();
        if (!HANDLER.equals(request.handlerId()) || schema == null
                || !schema.accepts(request.target().kind(), params)) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (!request.tier().allows(params.option())) return new Refusal(Refusal.Code.TIER_REQUIRED);
        Entity entity = resolve(request.level(), request.target());
        if (entity == null || !entity.isAlive()) return new Refusal(Refusal.Code.TARGET_LOST);
        if (request.writer().level() != request.level()) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (request.target().kind() == SELF && entity != request.writer()) {
            return new Refusal(Refusal.Code.NO_PERMISSION);
        }
        if (op.equals(COOLDOWN) && request.target().kind() == PLAYER && entity == request.writer()) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (request.tier().number("max_targets", 1) < 1 || params.magnitude() < request.tier().number("min", 0)
                || params.magnitude() > request.tier().number("max", Double.MAX_VALUE)) {
            return new Refusal(Refusal.Code.LIMIT_REACHED);
        }
        if (entity instanceof Projectile shot) return flight(request, shot);
        LivingEntity target = (LivingEntity) entity;
        if (op.equals(LINK) || op.equals(CAP)) return PrisonWrites.plan(request, target);
        StandPower power = op.equals(BARRIER) ? StandSlots.powers(target).stream()
                .filter(p -> p.hasPower() && p.isSummoned())
                .min(java.util.Comparator.comparingInt(p -> shield(p) != null ? 0 : 1)).orElse(null)
                : StandPower.get(target);
        if (power == null || !power.hasPower()) return new Refusal(Refusal.Code.NOT_OWNED);
        int ticks = (int) params.magnitude();
        CompoundTag tag = new CompoundTag();
        tag.putInt("Slot", power.getSlot());
        tag.putString("Stand", power.getPowerType().getId().toString());
        if (op.equals(BARRIER)) {
            if (!RainShieldEffect.eligible(power)) return new Refusal(Refusal.Code.INSUFFICIENT_RESOURCE);
            if (power.getSummonedStandEntity() != null) {
                tag.putUUID("Body", power.getSummonedStandEntity().getUUID());
            }
            if (ticks > request.tier().number("duration_ticks", 200)) return new Refusal(Refusal.Code.LIMIT_REACHED);
            RainShieldEffect active = shield(power);
            if (active == null && ticks == 0) return new Refusal(Refusal.Code.TARGET_LOST);
            if (active != null) tag.put("Before", active.toNBT());
            return one(request, ticks,
                    power.getSlot() + "/" + tag.get("Body") + "/" + (active == null ? "absent" : active.generation), tag);
        }
        if (power.getPowerType() != CATCH_THE_RAINBOW.get()) return new Refusal(Refusal.Code.NOT_OWNED);
        int before = power.getAbilityCooldown(RAIN_PRISON_NAME);
        tag.putInt("Before", before);
        tag.putInt("Total", power.getAbilityCooldownTotal(RAIN_PRISON_NAME));
        return one(request, Math.max(before, ticks),
                Integer.toString(power.getAbilityCooldownSets(RAIN_PRISON_NAME)), tag);
    }

    private static RainShieldEffect shield(StandPower power) {
        return power.userStandEffects.getEffectsOfType(SHIELD.get()).filter(effect -> !effect.isStopped())
                .findFirst().orElse(null);
    }

    private static WritePlan flight(WriteRequest request, Projectile shot) {
        Vec3 movement = shot.getDeltaMovement();
        if (shot.getTags().contains("rotp_golden_spin")
                || shot instanceof ModdedProjectileEntity modded && !modded.canBeDeflected(request.writer())
                || shot instanceof AbstractArrow arrow && (arrow.inGround || arrow.isNoPhysics())
                || movement.dot(request.writer().getBoundingBox().getCenter().subtract(shot.position())) <= 0) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        CompoundTag tag = new CompoundTag();
        if (shot.getOwner() != null) tag.putUUID("Owner", shot.getOwner().getUUID());
        tag.putDouble("X", movement.x);
        tag.putDouble("Y", movement.y);
        tag.putDouble("Z", movement.z);
        tag.putInt("Age", shot.tickCount);
        // The shot's identity survives ordinary movement between a quote and contact.
        return one(request, 0, shot.getUUID() + "/" + tag.get("Owner"), tag);
    }

    @Override
    public ApplyResult apply(ApplyContext ctx, WritePlan.Ready original) {
        WriteRequest request = ctx.request();
        WritePlan rechecked = plan(request);
        if (rechecked instanceof Refusal refusal) return refusal;
        if (!original.equals(rechecked)) return new Refusal(Refusal.Code.CONFLICT);
        CompoundTag tag = original.nativePlan();
        if (ctx.expiresAt().isPresent() && ctx.expiresAt().getAsLong() <= ctx.gameTime()) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        tag.putUUID("Record", ctx.recordId());
        var op = request.operationId();
        Entity entity = resolve(request.level(), request.target());
        tag.putUUID("Subject", entity.getUUID());
        int ticks = (int) original.effective().magnitude();
        if (op.equals(REFLECT)) {
            Projectile shot = (Projectile) entity;
            reverse(shot);
            shot.getPersistentData().putUUID(FLIGHT, ctx.recordId());
        } else if (op.equals(COOLDOWN)) {
            StandPower power = StandPower.get((LivingEntity) entity);
            power.restoreAbilityCooldown(RAIN_PRISON_NAME, ticks);
            tag.putInt("Revision", power.getAbilityCooldownSets(RAIN_PRISON_NAME));
            entity.getPersistentData().putUUID(TIMER, ctx.recordId());
        } else if (op.equals(BARRIER)) {
            StandPower power = StandSlots.power((LivingEntity) entity, tag.getInt("Slot"));
            RainShieldEffect current = shield(power);
            if (current != null) power.userStandEffects.removeEffect(current);
            if (ticks == 0) {
                entity.getPersistentData().putUUID(SHIELD_REMOVED, ctx.recordId());
            } else {
                RainShieldEffect next = SHIELD.get().create(request.level());
                next.generation = ctx.recordId();
                next.expires = Math.min(ctx.gameTime() + ticks, ctx.expiresAt().orElse(Long.MAX_VALUE));
                next.underlyingShield = current != null && (current.expires == 0 || current.underlyingShield);
                addShield(power, next);
            }
        } else {
            PrisonWrites.apply(ctx, tag);
        }
        return new Receipt(1, tag);
    }

    private static void addShield(StandPower power, RainShieldEffect effect) {
        StandSlots.inSlot(power.getUser(), power.getSlot(), () -> {
            power.userStandEffects.addEffect(effect);
            return null;
        });
    }

    private static void reverse(Projectile projectile) {
        // An exact reversal, with no new launch, owner transfer, random spread or speed gain.
        projectile.setDeltaMovement(projectile.getDeltaMovement().reverse());
        projectile.setYRot(projectile.getYRot() + 180.0F);
        projectile.setXRot(-projectile.getXRot());
        projectile.hasImpulse = true;
        projectile.hurtMarked = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (!shot.level().isClientSide() && shot.getPersistentData().hasUUID(FLIGHT)) {
            UUID record = shot.getPersistentData().getUUID(FLIGHT);
            shot.getPersistentData().remove(FLIGHT);
            OverwriteLifecycle.complete(shot.getServer(), HANDLER, record);
        }
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return resolveWrite(ctx, receipt, true);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return resolveWrite(ctx, receipt, false);
    }

    private RestoreOutcome resolveWrite(RestoreContext ctx, Receipt receipt, boolean undo) {
        if (receipt.version() != 1 || !HANDLER.equals(ctx.handlerId()) || ctx.participants().isEmpty()) {
            return RestoreOutcome.UNAVAILABLE;
        }
        CompoundTag tag = receipt.data();
        if (!tag.hasUUID("Record") || !tag.hasUUID("Writer") || !tag.hasUUID("Subject")
                || !ctx.recordId().equals(tag.getUUID("Record")) || !ctx.authorId().equals(tag.getUUID("Writer"))
                || !ctx.operationId().toString().equals(tag.getString("Op"))) return RestoreOutcome.CONFLICT;
        SubjectRef ref = ctx.participants().getFirst().subject();
        ServerLevel level = ctx.server().getLevel(ResourceKey.create(Registries.DIMENSION, ref.dimension()));
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        if (ctx.operationId().equals(LINK) || ctx.operationId().equals(CAP)) {
            return PrisonWrites.restore(level, ctx, tag, undo);
        }
        Entity entity = resolve(level, ref);
        if (entity == null) return RestoreOutcome.UNAVAILABLE;
        if (!entity.getUUID().equals(tag.getUUID("Subject"))) return RestoreOutcome.CONFLICT;
        if (!entity.isAlive()) return RestoreOutcome.FINISHED;
        if (entity instanceof Projectile shot) {
            if (!marked(shot, FLIGHT, ctx.recordId())) return RestoreOutcome.SUPERSEDED;
            if (shot instanceof AbstractArrow arrow && arrow.inGround) return RestoreOutcome.FINISHED;
            Vec3 incoming = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
            if (shot.getDeltaMovement().dot(incoming) >= 0
                    || !java.util.Objects.equals(shot.getOwner() == null ? null : shot.getOwner().getUUID(),
                            tag.hasUUID("Owner") ? tag.getUUID("Owner") : null)) return RestoreOutcome.SUPERSEDED;
            if (!undo) return RestoreOutcome.ACTIVE;
            reverse(shot);
            shot.getPersistentData().remove(FLIGHT);
            return RestoreOutcome.RESTORED;
        }
        StandPower power = StandSlots.power((LivingEntity) entity, tag.getInt("Slot"));
        if (power == null || !power.hasPower() || !power.getPowerType().getId().toString().equals(tag.getString("Stand"))) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (ctx.operationId().equals(BARRIER)) return restoreShield(ctx, tag, power, undo);
        if (!marked(entity, TIMER, ctx.recordId())) return RestoreOutcome.SUPERSEDED;
        int revision = power.getAbilityCooldownSets(RAIN_PRISON_NAME);
        if (revision != 0 && revision != tag.getInt("Revision")) return RestoreOutcome.SUPERSEDED;
        int remaining = power.getAbilityCooldown(RAIN_PRISON_NAME);
        int desired = (int) ctx.effective().magnitude();
        if (remaining > desired) return RestoreOutcome.SUPERSEDED;
        int before = tag.getInt("Before");
        int elapsed = remaining > 0 ? desired - remaining : (int) Math.min(before, ctx.gameTime() - ctx.createdAt());
        // A shortened timer that has run out still owes the rest of the original one until that would have ended.
        if (remaining == 0 && elapsed >= before) {
            entity.getPersistentData().remove(TIMER);
            return RestoreOutcome.FINISHED;
        }
        if (!undo) return RestoreOutcome.ACTIVE;
        power.restoreAbilityCooldown(RAIN_PRISON_NAME, Math.max(0, before - elapsed), tag.getInt("Total"));
        entity.getPersistentData().remove(TIMER);
        return RestoreOutcome.RESTORED;
    }

    static boolean marked(Entity entity, String key, UUID id) {
        var data = entity.getPersistentData();
        return data.hasUUID(key) && data.getUUID(key).equals(id);
    }

    private RestoreOutcome restoreShield(RestoreContext ctx, CompoundTag tag, StandPower power, boolean undo) {
        RainShieldEffect active = shield(power);
        boolean removed = ctx.effective().magnitude() == 0;
        if (removed) {
            if (active != null || !marked(power.getUser(), SHIELD_REMOVED, ctx.recordId())) return RestoreOutcome.SUPERSEDED;
        } else {
            if (active == null) return RestoreOutcome.FINISHED;
            if (!active.generation.equals(ctx.recordId())) return RestoreOutcome.SUPERSEDED;
        }
        CompoundTag before = tag.getCompound("Before");
        boolean putBack = !before.isEmpty() && (before.getLong("Expires") == 0
                || before.getLong("Expires") > ctx.gameTime() || before.getBoolean("Underlying"));
        if (putBack && (!RainShieldEffect.eligible(power) || tag.hasUUID("Body")
                && (power.getSummonedStandEntity() == null
                        || !tag.getUUID("Body").equals(power.getSummonedStandEntity().getUUID())))) {
            return RestoreOutcome.FINISHED;
        }
        if (!undo && (ctx.expiresAt().isEmpty() || ctx.expiresAt().getAsLong() > ctx.gameTime())) return RestoreOutcome.ACTIVE;
        if (active != null) power.userStandEffects.removeEffect(active);
        if (putBack) addShield(power, (RainShieldEffect) EntityCustomEffect.fromNBT(before, power.getUser().level()));
        power.getUser().getPersistentData().remove(SHIELD_REMOVED);
        return RestoreOutcome.RESTORED;
    }
}
