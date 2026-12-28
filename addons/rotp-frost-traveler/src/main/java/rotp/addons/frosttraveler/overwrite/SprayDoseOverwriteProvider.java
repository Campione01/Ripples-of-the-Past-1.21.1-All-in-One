package rotp.addons.frosttraveler.overwrite;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.entity.HealSprayEntity;
import rotp.addons.frosttraveler.entity.SprayBulletEntity;
import rotp.addons.frosttraveler.entity.SprayDose;
import rotp.addons.frosttraveler.state.CreamOngoingEffects;
import rotp.addons.frosttraveler.state.SprayImpacts;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Clears one shot. Only its native owner can re-enable delivery or reveal the remaining timed layers. */
public final class SprayDoseOverwriteProvider implements OverwriteProvider {
    public static final ResourceLocation HANDLER_ID = FrostTravelerAddon.id("spray_dose");
    public static final ResourceLocation ATTACK_DOSE = FrostTravelerAddon.id("sbr/attack_dose");
    public static final ResourceLocation HEALING_DOSE = FrostTravelerAddon.id("sbr/healing_dose");
    private static final Set<SubjectRef.Kind> TARGETS = Set.of(
            SubjectRef.Kind.PROJECTILE, SubjectRef.Kind.PLAYER, SubjectRef.Kind.MOB);
    private static final Map<ResourceLocation, OperationSchema> OPERATIONS = Map.of(
            ATTACK_DOSE, operation(ATTACK_DOSE, OperationSchema.Intent.BENEFICIAL),
            HEALING_DOSE, operation(HEALING_DOSE, OperationSchema.Intent.HOSTILE));

    private static OperationSchema operation(ResourceLocation id, OperationSchema.Intent intent) {
        OperationSchema.Mode mode = new OperationSchema.Mode(TARGETS, intent, OperationSchema.SelfAccess.DIRECT,
                Optional.empty(), Set.of(), Map.of());
        return new OperationSchema(id, 1, OperationSchema.Kind.STATE, Map.of("", mode));
    }

    @Override
    public Collection<OperationSchema> schema() {
        return OPERATIONS.values();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        OperationSchema operation = OPERATIONS.get(request.operationId());
        if (!HANDLER_ID.equals(request.handlerId()) || operation == null
                || !(request.target() instanceof SubjectRef.Entity subject)
                || !operation.accepts(subject.kind(), request.parameters()) || request.writer().level() != request.level()
                || !request.level().dimension().location().equals(subject.dimension())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (!request.tier().allows("") || request.tier().number("max_targets", 1) < 1) {
            return new Refusal(Refusal.Code.LIMIT_REACHED);
        }
        Entity entity = request.level().getEntity(subject.entityId());
        if (entity == null || !entity.isAlive()) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        boolean healing = HEALING_DOSE.equals(request.operationId());
        UUID shot;
        long revision;
        int lifetime = healing ? HealSprayEntity.LIFETIME_TICKS : SprayBulletEntity.LIFETIME_TICKS;
        int ticks = Math.min(lifetime, (int) request.tier().number("duration_ticks", lifetime));
        if (subject.kind() == SubjectRef.Kind.PROJECTILE) {
            SprayDose dose = SprayDose.of(entity);
            if (dose == null || !dose.eligible(healing)) {
                return new Refusal(Refusal.Code.WRONG_TARGET);
            }
            ticks = Math.min(ticks, lifetime - entity.tickCount);
            shot = entity.getUUID();
            revision = dose.revision();
        } else {
            if (!(entity instanceof LivingEntity living)
                    || (entity instanceof Player) != (subject.kind() == SubjectRef.Kind.PLAYER)) {
                return new Refusal(Refusal.Code.WRONG_TARGET);
            }
            var selection = CreamOngoingEffects.latestSpray(living, healing);
            if (selection == null) {
                return new Refusal(Refusal.Code.TARGET_LOST);
            }
            ticks = Math.min(ticks, selection.remaining());
            shot = selection.shot();
            revision = selection.generation();
        }
        if (ticks <= 0) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        CompoundTag nativePlan = new CompoundTag();
        nativePlan.putUUID("Shot", shot);
        nativePlan.putUUID("Target", subject.entityId());
        nativePlan.putBoolean("Healing", healing);
        WritePlan.Participant participant = new WritePlan.Participant(subject, conflictKey(shot),
                shot + "/" + revision, OptionalLong.empty());
        PriceTerms price = new PriceTerms("", 1, 1, Map.of(), operation.modes().get("").intent());
        return new WritePlan.Ready(request.parameters(), ticks, price, List.of(participant),
                Optional.empty(), Optional.empty(), nativePlan);
    }

    private static ResourceLocation conflictKey(UUID shot) {
        return FrostTravelerAddon.id("spray_dose/" + shot);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready ready) {
        WriteRequest request = context.request();
        WritePlan fresh = plan(request);
        if (fresh instanceof Refusal refusal) {
            return refusal;
        }
        if (!fresh.equals(ready)) {
            return new Refusal(Refusal.Code.CONFLICT);
        }
        if (context.expiresAt().isEmpty() || context.expiresAt().getAsLong() <= context.gameTime()
                || context.expiresAt().getAsLong() - context.gameTime() > ready.durationTicks()) {
            return new Refusal(Refusal.Code.LIMIT_REACHED);
        }
        CompoundTag data = ready.nativePlan();
        Entity entity = request.level().getEntity(data.getUUID("Target"));
        SprayDose dose = SprayDose.of(entity);
        boolean changed = dose != null
                ? dose.suppress(data.getBoolean("Healing"), context.recordId())
                : entity instanceof LivingEntity body && CreamOngoingEffects.suppressSpray(
                        body, data.getUUID("Shot"), context.recordId());
        if (!changed) {
            return new Refusal(Refusal.Code.CONFLICT);
        }
        data.putUUID("Record", context.recordId());
        return new Receipt(1, data);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, true);
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, false);
    }

    private static RestoreOutcome resolve(RestoreContext context, Receipt receipt, boolean inspect) {
        if (receipt.version() != 1) {
            return RestoreOutcome.UNAVAILABLE;
        }
        CompoundTag data = receipt.data();
        UUID record = context.recordId();
        boolean healing = data.getBoolean("Healing");
        if (!HANDLER_ID.equals(context.handlerId()) || !(healing ? HEALING_DOSE : ATTACK_DOSE).equals(context.operationId())
                || !data.hasUUID("Record") || !data.getUUID("Record").equals(record) || !data.hasUUID("Shot")
                || !data.hasUUID("Target") || context.participants().size() != 1
                || !(context.participants().getFirst().subject() instanceof SubjectRef.Entity subject)
                || !subject.entityId().equals(data.getUUID("Target"))
                || !context.participants().getFirst().conflictKey().equals(conflictKey(data.getUUID("Shot")))) {
            return RestoreOutcome.CONFLICT;
        }
        UUID shot = data.getUUID("Shot");
        UUID recipient = subject.entityId();
        boolean flight = subject.kind() == SubjectRef.Kind.PROJECTILE;
        if (flight) {
            if (!shot.equals(recipient)) {
                return RestoreOutcome.CONFLICT;
            }
            Entity projectile = find(context.server(), shot);
            SprayDose dose = SprayDose.of(projectile);
            if (dose != null) {
                if (!dose.ownedBy(record)) {
                    return RestoreOutcome.SUPERSEDED;
                }
                if (inspect) {
                    return RestoreOutcome.ACTIVE;
                }
                dose.restore(record);
                return RestoreOutcome.RESTORED;
            }
            recipient = SprayImpacts.get(context.server()).recipient(record, shot);
            if (recipient == null) {
                // Both projectile types are noSave. A miss or a purely instant impact leaves no reversible effect.
                return RestoreOutcome.FINISHED;
            }
        }
        Entity entity = find(context.server(), recipient);
        if (entity == null && context.reason() != RestoreContext.Reason.DEATH) {
            return RestoreOutcome.UNAVAILABLE;
        }
        RestoreOutcome outcome = entity instanceof LivingEntity body
                ? CreamOngoingEffects.restoreSpray(body, shot, record, inspect) : RestoreOutcome.FINISHED;
        if (flight && (outcome == RestoreOutcome.RESTORED || outcome == RestoreOutcome.FINISHED
                || outcome == RestoreOutcome.SUPERSEDED)) {
            SprayImpacts.get(context.server()).forget(record);
        }
        return outcome;
    }

    @Nullable
    private static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity target = level.getEntity(id);
            if (target != null && !target.isRemoved()) {
                return target;
            }
        }
        return null;
    }
}
