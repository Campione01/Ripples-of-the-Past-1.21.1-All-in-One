package rotp.addons.twentiethcenturyboy;

import static rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon.*;
import static rotp.core.api.overwrite.OperationSchema.Intent.*;
import static rotp.core.api.overwrite.Refusal.Code.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.*;
import rotp.core.powersystem.standpower.StandPower;

/** One immutable handler per operation. The entity owns the live layers, never the registry. */
enum LivingOverwrite implements OverwriteProvider {
    MOBILE("20thcb_mobile_guard", SubjectRef.Kind.SELF, BENEFICIAL, "mobile", "armor"),
    BREAK("20thcb_ground_break", SubjectRef.Kind.PLAYER, HOSTILE, "release", "kneel"),
    MOB("mob_ground_stasis", SubjectRef.Kind.MOB, HOSTILE, "stasis", "strip");

    static final ResourceLocation STAMINA = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_stamina");
    static final List<String> CORPSE_PARTS = List.of("ears", "left_eye", "right_eye", "head", "heart", "left_arm",
            "right_arm", "left_leg", "right_leg", "thorax", "spine");
    final ResourceLocation handler;
    final OperationSchema operation;

    LivingOverwrite(String path, SubjectRef.Kind target, OperationSchema.Intent intent, String first, String second) {
        handler = id(path);
        var mode = new OperationSchema.Mode(Set.of(target), intent, OperationSchema.SelfAccess.DIRECT,
                Optional.empty(), Set.of(), Map.of());
        operation = new OperationSchema(id("sbr/" + path), 1, OperationSchema.Kind.STATE, Map.of(first, mode, second, mode));
    }

    @Override
    public List<OperationSchema> schema() {
        return List.of(operation);
    }

    private static boolean part(TierView tier, String name) {
        return tier.unrestricted() || tier.heldParts().contains(
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + name));
    }

    private static boolean legs(TierView tier) {
        return part(tier, "left_leg") && part(tier, "right_leg");
    }

    private static boolean peak(TierView tier) {
        return CORPSE_PARTS.stream().allMatch(name -> part(tier, name));
    }

    private long duration(TierView tier, String option, LivingEntity user) {
        return switch (this) {
            case MOBILE -> (long) tier.number("duration_ticks", peak(tier) ? 600 : legs(tier) ? 400 : 200);
            case BREAK -> option.equals("release")
                    ? (long) tier.number("ban_ticks", part(tier, "right_eye") ? 240 : 100)
                    : (long) tier.number("kneel_ticks", part(tier, "left_eye") ? 200 : 100);
            case MOB -> BossLikeEntities.is(user) ? 100
                    : (long) tier.number("duration_ticks", part(tier, "head") ? 600 : 300);
        };
    }

    private static boolean eligible(ServerPlayer writer, Mob mob) {
        return mob.isAlive() && !mob.isRemoved() && !mob.isSpectator()
                && !CreatureBonds.isBondedTo(mob, writer.getUUID()) && !writer.isAlliedTo(mob);
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        var params = request.parameters();
        var writer = request.writer();
        var level = request.level();
        if (!handler.equals(request.handlerId()) || !operation.operationId().equals(request.operationId())
                || !(request.target() instanceof SubjectRef.Entity subject)
                || !operation.accepts(subject.kind(), params)) {
            return new Refusal(WRONG_TARGET);
        }
        if (!writer.isAlive() || writer.level() != level || !level.dimension().location().equals(subject.dimension())) {
            return new Refusal(TARGET_LOST);
        }
        var tier = request.tier();
        if (!tier.allows(params.option())) {
            return new Refusal(PART_REQUIRED);
        }
        if (this == MOBILE) {
            if (request.route() != WriteRequest.Route.SELF || !writer.getUUID().equals(subject.entityId())) {
                return new Refusal(WRONG_TARGET);
            }
            if (groundBanned(writer)) {
                return new Refusal(CONFLICT);
            }
        } else if (request.route() != WriteRequest.Route.CONTACT || request.evidence().contact().isEmpty()
                || writer.getUUID().equals(subject.entityId())) {
            return new Refusal(WRONG_TARGET);
        }
        LivingEntity primary = this == MOBILE ? writer
                : level.getEntity(subject.entityId()) instanceof LivingEntity living ? living : null;
        if (primary == null || !primary.isAlive() || primary.isRemoved()) {
            return new Refusal(TARGET_LOST);
        }

        var nativePlan = new CompoundTag();
        nativePlan.putUUID("writer", writer.getUUID());
        nativePlan.putString("handler", handler.toString());
        List<LivingEntity> targets = new ArrayList<>();
        targets.add(primary);
        switch (this) {
            case MOBILE -> {
                double speed = tier.number("speed", peak(tier) ? 1 : legs(tier) ? 0.75 : 0.4);
                nativePlan.putDouble("speed", params.option().equals("mobile") ? speed : 0);
            }
            case BREAK -> {
                if (!(primary instanceof ServerPlayer)) {
                    return new Refusal(WRONG_TARGET);
                }
                StandPower target = StandPower.get(primary);
                if (params.option().equals("release") && !worn(primary)
                        && (target == null || target.getPowerType() != STAND.get())) {
                    return new Refusal(NOT_OWNED);
                }
                StandPower power = StandPower.get(writer);
                if (power == null || !power.hasPower() || power.getStamina() < 40) {
                    return new Refusal(INSUFFICIENT_RESOURCE);
                }
                nativePlan.putString("payingStand", power.getPowerType().getId().toString());
            }
            case MOB -> {
                if (!(primary instanceof Mob mob)) {
                    return new Refusal(WRONG_TARGET);
                }
                if (!eligible(writer, mob)) {
                    return new Refusal(PROTECTED);
                }
                int count = (int) tier.number("max_targets", part(tier, "head") ? 6 : 1);
                double radius = tier.number("radius", part(tier, "head") ? 12 : 0);
                if (count > 1) {
                    level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(radius),
                            other -> other != mob && eligible(writer, other) && other.distanceToSqr(mob) <= radius * radius)
                            .stream().sorted(Comparator.comparingDouble((Mob other) -> other.distanceToSqr(mob))
                                    .thenComparing(Mob::getUUID)).limit(count - 1L).forEach(targets::add);
                }
            }
        }
        long longest = 0;
        var participants = new ArrayList<WritePlan.Participant>();
        for (LivingEntity target : targets) {
            long ticks = duration(tier, params.option(), target);
            longest = Math.max(longest, ticks);
            var ref = new SubjectRef.Entity(subject.kind(), subject.dimension(), target.getUUID());
            participants.add(new WritePlan.Participant(ref, id("grounding"), GroundLayers.generation(target),
                    this == MOB ? OptionalLong.of(ticks) : OptionalLong.empty()));
        }
        var price = new PriceTerms(params.option(), targets.size(), 1,
                this == BREAK ? Map.of(STAMINA, 40.0) : Map.of(), operation.modes().get(params.option()).intent());
        return new WritePlan.Ready(params, longest, price, participants, Optional.empty(), Optional.empty(), nativePlan);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        var request = context.request();
        var fresh = plan(request);
        if (fresh instanceof Refusal refusal) {
            return refusal;
        }
        if (!plan.equals(fresh)) {
            return new Refusal(CONFLICT);
        }
        long start = context.gameTime();
        long end = Math.min(context.expiresAt().orElse(Long.MAX_VALUE), start + plan.durationTicks());
        if (end <= start) {
            return new Refusal(TARGET_LOST);
        }
        var members = new ListTag();
        var targets = new ArrayList<LivingEntity>();
        for (var participant : plan.participants()) {
            var ref = (SubjectRef.Entity) participant.subject();
            LivingEntity target = this == MOBILE ? request.writer() : (LivingEntity) request.level().getEntity(ref.entityId());
            if (GroundLayers.has(target, context.recordId())) {
                return new Refusal(ALREADY_EXISTS);
            }
            long until = Math.min(end, start + participant.durationTicks().orElse(plan.durationTicks()));
            var layer = GroundLayers.layer(target, handler, context, plan.effective().option(),
                    plan.nativePlan().getDouble("speed"), until, end);
            layer.putString("generation", participant.generation());
            members.add(layer);
            targets.add(target);
        }
        // All members and payment are resolved before the first mutation.
        var data = new CompoundTag();
        data.putUUID("id", context.recordId());
        data.putUUID("writer", request.writer().getUUID());
        data.putString("operation", operation.operationId().toString());
        data.put("members", members);
        Receipt receipt = new Receipt(1, data);
        for (int i = 0; i < targets.size(); i++) {
            GroundLayers.add(targets.get(i), members.getCompound(i));
        }
        if (this == BREAK) {
            StandPower power = StandPower.get(request.writer());
            if (!power.isStaminaInfinite()) {
                power.setStamina(power.getStamina() - 40);
            }
        }
        return receipt;
    }

    private static LivingEntity resolve(MinecraftServer server, UUID subject) {
        for (var level : server.getAllLevels()) {
            if (level.getEntity(subject) instanceof LivingEntity user) {
                return user;
            }
        }
        return null;
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return visit(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return visit(context, receipt, false);
    }

    private RestoreOutcome visit(RestoreContext context, Receipt receipt, boolean undo) {
        if (receipt.version() != operation.receiptVersion()) {
            return RestoreOutcome.UNAVAILABLE;
        }
        CompoundTag data = receipt.data();
        var members = data.getList("members", Tag.TAG_COMPOUND);
        if (!context.operationId().equals(operation.operationId()) || !context.handlerId().equals(handler)
                || !data.hasUUID("id") || !context.recordId().equals(data.getUUID("id"))
                || !data.hasUUID("writer") || !context.authorId().equals(data.getUUID("writer"))
                || !operation.operationId().toString().equals(data.getString("operation"))
                || members.isEmpty() || members.size() != context.participants().size()) {
            return RestoreOutcome.CONFLICT;
        }
        var active = new ArrayList<LivingEntity>();
        boolean superseded = false;
        for (int i = 0; i < members.size(); i++) {
            var layer = members.getCompound(i);
            var participant = context.participants().get(i);
            if (!(participant.subject() instanceof SubjectRef.Entity ref)
                    || !id("grounding").equals(participant.conflictKey())
                    || !participant.generation().equals(layer.getString("generation"))
                    || !layer.hasUUID("subject") || !ref.entityId().equals(layer.getUUID("subject"))
                    || !layer.hasUUID("id") || !context.recordId().equals(layer.getUUID("id"))
                    || !handler.toString().equals(layer.getString("handler"))
                    || !context.effective().option().equals(layer.getString("mode"))) {
                return RestoreOutcome.CONFLICT;
            }
            LivingEntity target = resolve(context.server(), ref.entityId());
            if (target == null) {
                if (context.gameTime() < layer.getLong("end")
                        && !GroundLayers.Fallen.has(context.server(), context.recordId(), ref.entityId())) {
                    return RestoreOutcome.UNAVAILABLE;
                }
                continue;
            }
            CompoundTag held = GroundLayers.find(target, context.recordId());
            if (held == null) {
                superseded |= GroundLayers.otherWrite(target);
                continue;
            }
            if (!held.equals(layer)) {
                return RestoreOutcome.CONFLICT;
            }
            active.add(target);
        }
        if (active.isEmpty()) {
            return superseded ? RestoreOutcome.SUPERSEDED : RestoreOutcome.FINISHED;
        }
        for (LivingEntity target : active) {
            if (undo) {
                GroundLayers.remove(target, context.recordId(), context.gameTime());
            } else {
                GroundLayers.refresh(target, context.gameTime());
            }
        }
        if (undo) {
            return RestoreOutcome.RESTORED;
        }
        return active.stream().anyMatch(user -> GroundLayers.has(user, context.recordId()))
                ? RestoreOutcome.ACTIVE : RestoreOutcome.FINISHED;
    }

    @Override
    public void sync(RestoreContext context, Receipt receipt, ServerPlayer viewer) {
        if (receipt.version() != 1 || !context.handlerId().equals(handler)) {
            return;
        }
        for (var participant : context.participants()) {
            if (participant.subject() instanceof SubjectRef.Entity ref
                    && viewer.serverLevel().getEntity(ref.entityId()) instanceof LivingEntity user) {
                DefenseState state = DefenseState.find(user);
                if (state != null) {
                    state.sendTo(user, viewer);
                }
            }
        }
    }
}
