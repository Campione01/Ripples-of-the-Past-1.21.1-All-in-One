package rotp.addons.tusk.overwrite;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.ability.TuskBlockBarrageAbility.BlockAction;
import rotp.addons.tusk.effect.InfiniteSpinState;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The host owns authority, prices and the ledger. Each write owns one specific native field. */
public final class TuskOverwriteProvider implements OverwriteProvider {
    public static final ResourceLocation HANDLER = TuskAddon.id("nail_barrage");
    private static final ResourceLocation PULL = TuskAddon.id("sbr/nail_pull_pause");
    private static final ResourceLocation SEAL = TuskAddon.id("sbr/nail_barrage_seal");
    private static final ResourceLocation RECOVERY = TuskAddon.id("sbr/barrage_recovery");
    private static final int MAX_TICKS = 100;
    private static final Map<ResourceLocation, OperationSchema> SCHEMAS = Map.of(
            PULL, new OperationSchema(PULL, 1, OperationSchema.Kind.STATE, Map.of("", new OperationSchema.Mode(
                    Set.of(Kind.SELF, Kind.PLAYER, Kind.MOB), Intent.BENEFICIAL, OperationSchema.SelfAccess.DIRECT,
                    Optional.empty(), Set.of(), Map.of()))),
            SEAL, OperationSchema.simple(SEAL, OperationSchema.Kind.STATE, Kind.PROJECTILE, Intent.HOSTILE),
            RECOVERY, OperationSchema.simple(RECOVERY, OperationSchema.Kind.EVENT, Kind.STAND, Intent.HOSTILE));

    @Override
    public Collection<OperationSchema> schema() {
        return SCHEMAS.values();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        var op = request.operationId();
        var schema = SCHEMAS.get(op);
        SubjectRef subject = request.target();
        if (!HANDLER.equals(request.handlerId()) || schema == null
                || !schema.accepts(subject.kind(), request.parameters()) || request.parameters().permanent()) {
            return new Refusal(Code.WRONG_TARGET);
        }
        if (!request.tier().allows("") || request.tier().number("max_targets", 1) < 1) {
            return new Refusal(Code.TIER_REQUIRED);
        }
        ServerLevel level = request.level();
        if (!level.dimension().location().equals(subject.dimension())) {
            return new Refusal(Code.TARGET_LOST);
        }

        long duration = Math.min(MAX_TICKS, (long) request.tier().number("duration_ticks", MAX_TICKS));
        String generation;
        if (subject instanceof SubjectRef.Stand ref) {
            TuskEntity stand = resolveStand(level, ref);
            if (stand == null || !(stand.getCurStandAction() instanceof BlockAction action) || !action.canInterrupt()
                    || ref.action().isPresent() && !ref.action().get().equals(action.generation())) {
                return new Refusal(Code.TARGET_LOST);
            }
            if (action.remainingCells() > request.tier().number("max_path_cells", 30)) {
                return new Refusal(Code.LIMIT_REACHED);
            }
            generation = action.generation().toString();
            subject = new SubjectRef.Stand(ref.dimension(), ref.userId(), ref.standId(),
                    OptionalInt.of(stand.getStandSlot()), Optional.of(stand.getUUID()), Optional.of(action.generation()));
            duration = 0;
        } else if (subject instanceof SubjectRef.Entity ref) {
            if (duration < 1) return new Refusal(Code.LIMIT_REACHED);
            Entity target = level.getEntity(ref.entityId());
            if (target == null || !target.isAlive()) return new Refusal(Code.TARGET_LOST);
            if (op.equals(PULL)) {
                if (!(target instanceof LivingEntity body) || body instanceof StandEntity
                        || ref.kind() != (body == request.writer() ? Kind.SELF : body instanceof Player ? Kind.PLAYER : Kind.MOB)) {
                    return new Refusal(Code.WRONG_TARGET);
                }
                generation = InfiniteSpinState.pullGeneration(level, body);
                if (generation == null) return new Refusal(Code.TARGET_LOST);
                if (InfiniteSpinState.hasPause(level, body, request.gameTime())) return new Refusal(Code.ALREADY_EXISTS);
            } else {
                if (!(target instanceof NailEntity nail) || !nail.hasBlockBarrageTrigger()) {
                    return new Refusal(Code.WRONG_TARGET);
                }
                generation = nail.getUUID().toString();
                if (BarrageSeals.active(request.server(), nail.getUUID(), request.gameTime())) {
                    return new Refusal(Code.ALREADY_EXISTS);
                }
            }
        } else {
            return new Refusal(Code.WRONG_TARGET);
        }

        var participant = new WritePlan.Participant(subject, op, generation, OptionalLong.empty());
        var price = new PriceTerms("", 1, 1, Map.of(), schema.modes().get("").intent());
        return new WritePlan.Ready(request.parameters(), duration, price, List.of(participant),
                Optional.empty(), Optional.empty(), new CompoundTag());
    }

    @Nullable
    private static TuskEntity resolveStand(ServerLevel level, SubjectRef.Stand ref) {
        if (!TuskAddon.TUSK.getId().equals(ref.standId())) return null;
        Entity user = level.getEntity(ref.userId());
        if (!(user instanceof LivingEntity owner)) return null;
        Entity candidate = ref.manifestation().isPresent()
                ? level.getEntity(ref.manifestation().get()) : Act4Nails.stand(owner);
        return candidate instanceof TuskEntity stand && stand.getUser() == owner
                && ref.slot().orElse(stand.getStandSlot()) == stand.getStandSlot() ? stand : null;
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready ready) {
        WriteRequest request = context.request();
        WritePlan current = plan(request);
        if (current instanceof Refusal refusal) return refusal;
        if (!ready.equals(current)) return new Refusal(Code.CONFLICT);

        var participant = ready.participants().getFirst();
        CompoundTag data = new CompoundTag();
        if (participant.subject() instanceof SubjectRef.Stand ref) {
            TuskEntity stand = resolveStand(request.level(), ref);
            if (stand == null || !(stand.getCurStandAction() instanceof BlockAction action)) {
                return new Refusal(Code.TARGET_LOST);
            }
            CompoundTag recovery = action.interrupt(context.recordId());
            if (recovery == null) return new Refusal(Code.TARGET_LOST);
            data.put("Recovery", recovery);
        } else {
            var ref = (SubjectRef.Entity) participant.subject();
            long until = Math.min(context.gameTime() + ready.durationTicks(), context.expiresAt().orElse(Long.MAX_VALUE));
            if (until <= context.gameTime()) return new Refusal(Code.TARGET_LOST);
            if (request.operationId().equals(PULL)) {
                LivingEntity body = (LivingEntity) request.level().getEntity(ref.entityId());
                InfiniteSpinState.pausePull(request.level(), body, context.recordId(), until);
            } else {
                BarrageSeals.apply(request.server(), ref.entityId(), context.recordId(), until);
            }
            data.putLong("Until", until);
        }
        data.putUUID("Record", context.recordId());
        data.putString("Native", participant.generation());
        return new Receipt(1, data);
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, false);
    }

    private static RestoreOutcome resolve(RestoreContext context, Receipt receipt, boolean undo) {
        if (receipt.version() != 1 || !HANDLER.equals(context.handlerId()) || !SCHEMAS.containsKey(context.operationId())) {
            return RestoreOutcome.UNAVAILABLE;
        }
        CompoundTag data = receipt.data();
        if (context.participants().size() != 1 || !data.hasUUID("Record")
                || !context.recordId().equals(data.getUUID("Record"))) return RestoreOutcome.CONFLICT;
        var participant = context.participants().getFirst();
        var op = context.operationId();
        if (!op.equals(participant.conflictKey()) || !participant.generation().equals(data.getString("Native"))) {
            return RestoreOutcome.CONFLICT;
        }
        var subject = participant.subject();
        ServerLevel level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, subject.dimension()));
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        if (op.equals(RECOVERY) && subject instanceof SubjectRef.Stand ref) {
            TuskEntity stand = resolveStand(level, ref);
            if (stand == null) return level.getEntity(ref.userId()) == null
                    ? RestoreOutcome.UNAVAILABLE : RestoreOutcome.FINISHED;
            if (!(stand.getCurStandAction() instanceof BlockAction action)) return RestoreOutcome.FINISHED;
            return action.recoverWrite(context.recordId(), data.getCompound("Recovery"), undo);
        }
        if (subject instanceof SubjectRef.Entity ref) {
            Entity target = level.getEntity(ref.entityId());
            if (op.equals(SEAL)) {
                return BarrageSeals.resolve(context.server(), ref.entityId(), context.recordId(),
                        target instanceof NailEntity, context.gameTime(), undo);
            }
            if (op.equals(PULL)) {
                if (!(target instanceof LivingEntity body)) return RestoreOutcome.UNAVAILABLE;
                return InfiniteSpinState.resolvePause(level, body, context.recordId(), participant.generation(),
                        context.gameTime(), undo);
            }
        }
        return RestoreOutcome.CONFLICT;
    }
}
