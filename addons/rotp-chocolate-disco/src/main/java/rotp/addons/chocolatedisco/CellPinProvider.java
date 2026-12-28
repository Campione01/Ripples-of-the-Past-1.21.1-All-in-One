package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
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

/** Each target keeps its own cell. Movement and outgoing shots are independent fields. */
public final class CellPinProvider implements OverwriteProvider {
    static final ResourceLocation HANDLER = ResourceLocation.fromNamespaceAndPath(MOD_ID, "cell_pin");
    private static final ResourceLocation HEAD = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_head");
    private static final OperationSchema.Mode MODE = new OperationSchema.Mode(Set.of(SubjectRef.Kind.MOB),
            OperationSchema.Intent.HOSTILE, OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of());
    private static final OperationSchema SCHEMA = new OperationSchema(
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "sbr/mob_cell_pin"), 1, OperationSchema.Kind.STATE,
            Map.of("pin", MODE, "shots", MODE));

    @Override
    public List<OperationSchema> schema() {
        return List.of(SCHEMA);
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        if (!HANDLER.equals(request.handlerId()) || !SCHEMA.operationId().equals(request.operationId())
                || !(request.target() instanceof SubjectRef.Entity target)
                || !SCHEMA.accepts(target.kind(), request.parameters())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        ServerLevel level = request.level();
        if (request.writer().level() != level || !target.dimension().equals(level.dimension().location())
                || !(level.getEntity(target.entityId()) instanceof Mob struck) || !eligible(struck)) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        boolean domain = request.route() == WriteRequest.Route.DOMAIN;
        var tier = request.tier();
        int limit = (int) Math.min(domain ? 6 : 1, tier.number("max_targets", tier.unrestricted() ? 6 : 1));
        long duration = (long) Math.min(domain ? 600 : 300,
                tier.number("duration_ticks", tier.unrestricted() ? 600 : 300));
        String mode = request.parameters().option();
        if (!tier.allows(mode) || limit < 1 || duration < 1) return new Refusal(Refusal.Code.LIMIT_REACHED);
        var selected = new ArrayList<Mob>();
        selected.add(struck);
        if (domain) {
            if (request.evidence().realmSession().isEmpty()) return new Refusal(Refusal.Code.NO_PERMISSION);
            if (!tier.unrestricted() && !tier.heldParts().contains(HEAD)) return new Refusal(Refusal.Code.PART_REQUIRED);
            double radius = Math.min(12, tier.number("radius", tier.unrestricted() ? 12 : 0));
            if (limit < 2 || radius <= 0) return new Refusal(Refusal.Code.TIER_REQUIRED);
            var writer = request.writer();
            if (struck.distanceToSqr(writer) > radius * radius) return new Refusal(Refusal.Code.OUT_OF_REACH);
            level.getEntitiesOfClass(Mob.class, writer.getBoundingBox().inflate(radius),
                    mob -> mob != struck && eligible(mob) && mob.distanceToSqr(writer) <= radius * radius)
                    .stream().sorted(Comparator.comparingDouble((Mob mob) -> mob.distanceToSqr(writer))
                            .thenComparing(Mob::getUUID))
                    .limit(limit - 1).forEach(selected::add);
        } else if (request.route() != WriteRequest.Route.MARK && request.route() != WriteRequest.Route.CONTACT) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (request.route() == WriteRequest.Route.CONTACT ? request.evidence().contact().isEmpty()
                : request.evidence().mark().filter(target.entityId()::equals).isEmpty()) {
            return new Refusal(Refusal.Code.NO_PERMISSION);
        }

        var field = HANDLER.withSuffix("/" + mode);
        var members = new ArrayList<WritePlan.Participant>();
        var cells = new CompoundTag();
        for (Mob mob : selected) {
            UUID id = mob.getUUID();
            long cell = mob.blockPosition().asLong();
            var subject = new SubjectRef.Entity(SubjectRef.Kind.MOB, target.dimension(), id);
            var prior = CellPinState.active(level, id, mode, request.gameTime());
            String generation = cell + "/" + (prior == null ? "-" : prior.id().toString());
            members.add(new WritePlan.Participant(subject, field, generation, OptionalLong.empty()));
            cells.putLong(id.toString(), cell);
        }
        var price = new PriceTerms(mode, members.size(), 1, Map.of(), MODE.intent());
        return new WritePlan.Ready(request.parameters(), duration, price, members,
                Optional.empty(), Optional.empty(), cells);
    }

    private static boolean eligible(Mob mob) {
        return mob.isAlive() && !mob.isSpectator() && !mob.getType().is(GridSight.OPTICAL_IMAGES);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready selected) {
        var check = plan(context.request());
        if (check instanceof Refusal refusal) return refusal;
        var fresh = (WritePlan.Ready) check;
        long end = context.expiresAt().orElse(0);
        if (end <= context.gameTime() || end - context.gameTime() > fresh.durationTicks()
                || selected.dependency().isPresent() || selected.durationTicks() != fresh.durationTicks()
                || !fresh.effective().equals(selected.effective()) || !fresh.price().equals(selected.price())
                || !fresh.nativePlan().equals(selected.nativePlan())
                || fresh.participants().size() != selected.participants().size()) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        // The host may shorten individual deadlines for resistance. All other membership must still match.
        for (int i = 0; i < selected.participants().size(); i++) {
            var member = selected.participants().get(i);
            var live = fresh.participants().get(i);
            if (!live.subject().equals(member.subject()) || !live.conflictKey().equals(member.conflictKey())
                    || !live.generation().equals(member.generation()) || member.durationTicks().orElse(1) <= 0) {
                return new Refusal(Refusal.Code.TARGET_LOST);
            }
        }

        var level = context.request().level();
        var state = CellPinState.get(level);
        if (state.contains(context.recordId())) return new Refusal(Refusal.Code.CONFLICT);
        var saved = new CompoundTag();
        saved.putUUID("record", context.recordId());
        saved.putString("dimension", level.dimension().location().toString());
        saved.putString("mode", selected.effective().option());
        saved.putLong("order", state.nextOrder());
        saved.put("cells", fresh.nativePlan());
        var receipt = new Receipt(SCHEMA.receiptVersion(), saved);
        var layers = layers(saved, selected.participants(), context.gameTime(), end);
        state.install(context.recordId(), layers, context.gameTime());
        return receipt;
    }

    private static Map<UUID, CellPinState.Layer> layers(CompoundTag saved, List<WritePlan.Participant> members,
            long start, long end) {
        var cells = saved.getCompound("cells");
        var result = new HashMap<UUID, CellPinState.Layer>();
        for (var member : members) {
            UUID mob = ((SubjectRef.Entity) member.subject()).entityId();
            long duration = Math.min(end - start, member.durationTicks().orElse(end - start));
            result.put(mob, new CellPinState.Layer(saved.getUUID("record"), saved.getString("mode"),
                    BlockPos.of(cells.getLong(mob.toString())), saved.getLong("order"), start + duration));
        }
        return result;
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return change(context, receipt, false);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return change(context, receipt, true);
    }

    private static RestoreOutcome change(RestoreContext context, Receipt receipt, boolean reconnect) {
        if (receipt.version() != SCHEMA.receiptVersion()) return RestoreOutcome.UNAVAILABLE;
        var saved = receipt.data();
        var dimension = ResourceLocation.tryParse(saved.getString("dimension"));
        String mode = saved.getString("mode");
        var cells = saved.getCompound("cells");
        if (dimension == null || !HANDLER.equals(context.handlerId()) || !SCHEMA.operationId().equals(context.operationId())
                || !saved.hasUUID("record") || !saved.getUUID("record").equals(context.recordId())
                || !mode.equals(context.effective().option()) || !SCHEMA.modes().containsKey(mode)
                || saved.getLong("order") < 1 || context.expiresAt().isEmpty()
                || context.participants().isEmpty() || context.participants().size() != cells.size()) {
            return RestoreOutcome.CONFLICT;
        }
        for (var member : context.participants()) {
            if (!(member.subject() instanceof SubjectRef.Entity mob) || mob.kind() != SubjectRef.Kind.MOB
                    || !mob.dimension().equals(dimension) || !cells.contains(mob.entityId().toString(), Tag.TAG_LONG)
                    || !member.conflictKey().equals(HANDLER.withSuffix("/" + mode))) return RestoreOutcome.CONFLICT;
        }
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        var layers = layers(saved, context.participants(), context.createdAt(), context.expiresAt().getAsLong());
        var state = CellPinState.get(level);
        if (layers.size() != cells.size()) return RestoreOutcome.CONFLICT;
        if (reconnect) {
            return state.install(context.recordId(), layers, context.gameTime())
                    ? RestoreOutcome.ACTIVE : RestoreOutcome.FINISHED;
        }
        return state.remove(context.recordId(), layers.keySet()) ? RestoreOutcome.RESTORED : RestoreOutcome.FINISHED;
    }
}
