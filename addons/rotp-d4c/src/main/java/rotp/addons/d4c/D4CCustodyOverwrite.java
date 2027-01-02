package rotp.addons.d4c;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Kind;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Four private observations and the reversible release of one native suppression. */
final class D4CCustodyOverwrite implements OverwriteProvider {
    static final ResourceLocation HANDLER = D4CAddon.id("custody");
    private static final PriceTerms PRICE = new PriceTerms("", 1, 1, Map.of(), Intent.BENEFICIAL);

    enum Op {
        SPRINGS("spring_sight", SubjectRef.Kind.AREA, 1200),
        PARTS("companion_parts", SubjectRef.Kind.MOB, 300),
        DIRECTION("companion_direction", SubjectRef.Kind.SELF, 300),
        RELIEF("restore_companion_blessings", SubjectRef.Kind.MOB, 0),
        LINK("vessel_link", SubjectRef.Kind.MOB, 200);

        final ResourceLocation id;
        final OperationSchema schema;
        final int duration;

        Op(String name, SubjectRef.Kind target, int duration) {
            this.id = D4CAddon.id("sbr/" + name);
            this.schema = OperationSchema.simple(id, duration == 0 ? Kind.EVENT : Kind.STATE, target, Intent.BENEFICIAL);
            this.duration = duration;
        }

        static @Nullable Op find(ResourceLocation id) {
            for (Op op : values()) if (op.id.equals(id)) return op;
            return null;
        }
    }

    static void register() {
        OverwriteProviders.register(D4CAddon.MOD_ID, HANDLER, new D4CCustodyOverwrite());
    }

    @Override
    public Collection<OperationSchema> schema() {
        return Arrays.stream(Op.values()).map(op -> op.schema).toList();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        Op op = Op.find(request.operationId());
        var writer = request.writer();
        var target = request.target();
        var tier = request.tier();
        if (op == null || !HANDLER.equals(request.handlerId()) || !op.schema.accepts(target.kind(), request.parameters())
                || writer.level() != request.level() || !target.dimension().equals(request.level().dimension().location())) {
            return new Refusal(Code.WRONG_TARGET);
        }
        if (!writer.isAlive() || writer.isRemoved()) return new Refusal(Code.TARGET_LOST);
        if (!tier.allows("")) return new Refusal(Code.TIER_REQUIRED);
        if (tier.number("max_targets", 1) < 1) return new Refusal(Code.LIMIT_REACHED);

        int ticks = (int) Math.min(op.duration, tier.number("duration_ticks", op.duration));
        if (op != Op.RELIEF && ticks <= 0) return new Refusal(Code.LIMIT_REACHED);
        var data = new CompoundTag();
        data.putUUID("writer", writer.getUUID());
        if (op == Op.SPRINGS || op == Op.DIRECTION) {
            double radius = Math.min(64, tier.number("radius", 64));
            if (radius <= 0) return new Refusal(Code.LIMIT_REACHED);
            data.putDouble("radius", radius);
            if (op == Op.SPRINGS) {
                if (request.route() != WriteRequest.Route.WORLD || !(target instanceof SubjectRef.Area)) {
                    return new Refusal(Code.WRONG_TARGET);
                }
                // The grant follows the writer. A spring appearing during the window is also visible.
                return ready(request, op, ticks, writer.getUUID().toString(), null, data);
            }
            if (request.route() != WriteRequest.Route.SELF || !(target instanceof SubjectRef.Entity self)
                    || !self.entityId().equals(writer.getUUID())) return new Refusal(Code.WRONG_TARGET);
            var nearest = D4CCustodyEvidence.nearest(writer, radius);
            if (nearest == null) return new Refusal(Code.TARGET_LOST);
            data.putUUID("holder", nearest.holder());
            return ready(request, op, ticks, nearest.holder() + "/" + nearest.generation(), null, data);
        }

        if (!(target instanceof SubjectRef.Entity entity)) return new Refusal(Code.WRONG_TARGET);
        boolean marked = request.route() == WriteRequest.Route.MARK
                && request.evidence().mark().filter(entity.entityId()::equals).isPresent();
        boolean touched = request.route() == WriteRequest.Route.CONTACT && request.evidence().contact().isPresent();
        if (!marked && !(op == Op.RELIEF && touched)) return new Refusal(Code.WRONG_TARGET);
        if (!(request.level().getEntity(entity.entityId()) instanceof LivingEntity holder) || !holder.isAlive()
                || holder.isRemoved()) return new Refusal(Code.TARGET_LOST);
        if (holder instanceof Player || holder instanceof StandEntity) return new Refusal(Code.WRONG_TARGET);
        data.putUUID("holder", holder.getUUID());
        if (op == Op.LINK) {
            var linked = D4CCustodyEvidence.linkedUser(holder);
            if (linked == null) return new Refusal(Code.TARGET_LOST);
            long generation = D4CLoveTrainManga.linkGeneration(holder);
            data.putUUID("user", linked.getUUID());
            data.putLong("generation", generation);
            return ready(request, op, ticks, linked.getUUID() + "/" + generation, null, data);
        }
        if (!D4CCustodyEvidence.companion(holder) || BossLikeEntities.is(holder)) {
            return new Refusal(Code.WRONG_TARGET);
        }
        if (op == Op.PARTS) {
            int all = D4CSaintCorpse.parts().size();
            int limit = (int) Math.min(all, tier.number("max_parts", all));
            if (limit < 1) return new Refusal(Code.LIMIT_REACHED);
            var report = D4CCustodyEvidence.report(holder);
            if (report.parts().isEmpty()) return new Refusal(Code.TARGET_LOST);
            data.putInt("limit", limit);
            return ready(request, op, ticks, report.generation(), null, data);
        }
        if (!D4CCustodyEvidence.allied(writer, holder)) return new Refusal(Code.NO_PERMISSION);
        var original = D4CNpcCustody.suppression(holder);
        if (!original.hasUUID("record") || !original.hasUUID("npc") || !holder.getUUID().equals(original.getUUID("npc"))
                || original.getLong("until") <= request.gameTime() || !D4CNpcCustody.suppressed(holder)) {
            return new Refusal(Code.TARGET_LOST);
        }
        long generation = D4CNpcCustody.suppressionGeneration(holder);
        UUID dependency = original.getUUID("record");
        data.putLong("generation", generation);
        data.put("original", original);
        return ready(request, op, original.getLong("until") - request.gameTime(), dependency + "/" + generation,
                dependency, data);
    }

    private static WritePlan.Ready ready(WriteRequest request, Op op, long ticks, String generation,
            @Nullable UUID dependency, CompoundTag data) {
        // Independent readers of one subject never evict each other's reports.
        var key = op == Op.RELIEF ? D4CAddon.id("passive_suppression")
                : D4CAddon.id(op.id.getPath() + "/" + request.writer().getUUID());
        var member = new WritePlan.Participant(request.target(), key, generation, OptionalLong.empty());
        return new WritePlan.Ready(request.parameters(), ticks, PRICE, List.of(member), Optional.ofNullable(dependency),
                Optional.empty(), data);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready selected) {
        var request = context.request();
        WritePlan fresh = plan(request);
        if (fresh instanceof Refusal refused) return refused;
        if (!selected.equals(fresh)) return new Refusal(Code.TARGET_LOST);
        long until = context.expiresAt().orElse(0);
        if (until <= context.gameTime() || until - context.gameTime() > selected.durationTicks()) {
            return new Refusal(Code.CONFLICT);
        }
        Op op = Op.find(request.operationId());
        var evidence = selected.nativePlan();
        // Persist only the binding and undo fields. The host owns the operation, author, subjects and deadline.
        var data = new CompoundTag();
        data.putUUID("record", context.recordId());
        data.putUUID("writer", request.writer().getUUID());
        data.putString("operation", request.operationId().toString());
        if (op != Op.SPRINGS) data.putUUID("holder", evidence.getUUID("holder"));
        if (op == Op.RELIEF) {
            var original = evidence.getCompound("original");
            if (original.getLong("until") != until || context.recordId().equals(original.getUUID("record"))
                    || !(request.level().getEntity(data.getUUID("holder")) instanceof LivingEntity holder)) {
                return new Refusal(Code.CONFLICT);
            }
            var parts = D4CCustodyEvidence.report(holder).equipped();
            data.put("original", original.copy());
            data.putLong("generation", evidence.getLong("generation"));
            if (!D4CNpcCustody.restore(request.writer(), holder, original)) return new Refusal(Code.CONFLICT);
            try {
                D4CCorpseService.refreshCompanion(holder, parts);
            } catch (RuntimeException error) {
                if (!D4CNpcCustody.resumeSuppression(holder, original, data.getLong("generation"))) throw error;
                return new Refusal(Code.CONFLICT);
            }
        } else {
            if (op == Op.SPRINGS || op == Op.DIRECTION) data.putDouble("radius", evidence.getDouble("radius"));
            if (op == Op.PARTS) data.putInt("limit", evidence.getInt("limit"));
            if (op == Op.LINK) {
                data.putUUID("user", evidence.getUUID("user"));
                data.putLong("generation", evidence.getLong("generation"));
            }
            if (!D4CCustodyViews.open(request.writer(), op, data, request.target().dimension(), until)) {
                return new Refusal(Code.ALREADY_EXISTS);
            }
        }
        return new Receipt(1, data);
    }

    private static @Nullable Op binding(RestoreContext context, Receipt receipt, CompoundTag data) {
        Op op = Op.find(context.operationId());
        if (op == null || !HANDLER.equals(context.handlerId()) || receipt.version() != 1
                || !data.hasUUID("record") || !context.recordId().equals(data.getUUID("record"))
                || !data.hasUUID("writer") || !context.authorId().equals(data.getUUID("writer"))
                || !op.id.toString().equals(data.getString("operation")) || context.participants().size() != 1
                || context.expiresAt().isEmpty()) return null;
        var subject = context.participants().getFirst().subject();
        if (!op.schema.accepts(subject.kind(), context.effective())) return null;
        if (op != Op.SPRINGS && !data.hasUUID("holder")) return null;
        if (op != Op.SPRINGS && (!(subject instanceof SubjectRef.Entity entity)
                || !entity.entityId().equals(op == Op.DIRECTION ? context.authorId() : data.getUUID("holder")))) {
            return null;
        }
        if (op == Op.LINK && (!data.hasUUID("user") || !data.contains("generation"))) return null;
        if (op == Op.PARTS && (data.getInt("limit") < 1 || data.getInt("limit") > D4CSaintCorpse.parts().size())) return null;
        if ((op == Op.SPRINGS || op == Op.DIRECTION)
                && !(data.getDouble("radius") > 0 && data.getDouble("radius") <= 64)) return null;
        return op;
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        var data = receipt.data();
        Op op = binding(context, receipt, data);
        if (op == null) return RestoreOutcome.UNAVAILABLE;
        if (op == Op.RELIEF) return relief(context, data, true);
        return D4CCustodyViews.close(context, op);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        var data = receipt.data();
        Op op = binding(context, receipt, data);
        if (op == null) return RestoreOutcome.UNAVAILABLE;
        if (op == Op.RELIEF) return relief(context, data, false);
        return D4CCustodyViews.reconnect(context, op, data);
    }

    private static RestoreOutcome relief(RestoreContext context, CompoundTag data, boolean undo) {
        var original = data.getCompound("original");
        if (!original.hasUUID("record") || !original.hasUUID("npc") || !data.contains("generation")
                || !original.getUUID("npc").equals(data.getUUID("holder"))
                || original.getLong("until") != context.expiresAt().orElseThrow()) return RestoreOutcome.UNAVAILABLE;
        boolean rollback = context.reason() == RestoreContext.Reason.CLEANUP;
        if (context.dependency().isEmpty() || original.getLong("until") <= context.gameTime()
                || undo && !rollback && context.reason() != RestoreContext.Reason.MANUAL) return RestoreOutcome.FINISHED;
        if (!original.getUUID("record").equals(context.dependency().get())) return RestoreOutcome.CONFLICT;
        var dimension = context.participants().getFirst().subject().dimension();
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null || !(level.getEntity(data.getUUID("holder")) instanceof LivingEntity holder)) {
            return RestoreOutcome.UNAVAILABLE;
        }
        if (!D4CCustodyEvidence.companion(holder) || BossLikeEntities.is(holder)) return RestoreOutcome.FINISHED;
        long generation = data.getLong("generation");
        if (D4CNpcCustody.suppressionGeneration(holder) != generation) return RestoreOutcome.SUPERSEDED;
        var current = D4CNpcCustody.suppression(holder);
        if (!current.isEmpty()) return current.equals(original) ? RestoreOutcome.FINISHED : RestoreOutcome.SUPERSEDED;
        if (!undo) return RestoreOutcome.ACTIVE;
        return D4CNpcCustody.resumeSuppression(holder, original, generation)
                ? RestoreOutcome.RESTORED : RestoreOutcome.CONFLICT;
    }

    @Override
    public void sync(RestoreContext context, Receipt receipt, ServerPlayer viewer) {
        if (!viewer.getUUID().equals(context.authorId()) || viewer.server != context.server()) return;
        var data = receipt.data();
        var op = binding(context, receipt, data);
        if (op != null && op != Op.RELIEF) D4CCustodyViews.sync(context, viewer);
    }
}
