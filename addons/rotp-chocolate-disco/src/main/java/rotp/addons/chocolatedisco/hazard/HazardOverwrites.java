package rotp.addons.chocolatedisco.hazard;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;
import static rotp.core.api.overwrite.OperationSchema.Intent.BENEFICIAL;
import static rotp.core.api.overwrite.OperationSchema.Intent.HOSTILE;
import static rotp.core.api.overwrite.OperationSchema.Kind.EVENT;
import static rotp.core.api.overwrite.OperationSchema.Kind.STATE;
import static rotp.core.api.overwrite.SubjectRef.Kind.*;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Route;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The host persists the timed windows. The server keeps only their active projections. */
public final class HazardOverwrites implements OverwriteProvider {
    static final ResourceLocation HANDLER = id("hazard");
    private static final ResourceLocation SPREAD = id("sbr/nail_spread");
    private static final ResourceLocation SEAL = id("sbr/held_hazard_seal");
    static final ResourceLocation DIRECTION = id("sbr/volley_direction");
    private static final ResourceLocation SUPPRESS = id("sbr/exit_suppression");
    private static final Map<ResourceLocation, OperationSchema> SCHEMAS = Map.of(
            SPREAD, new OperationSchema(SPREAD, 1, STATE, Map.of("", new Mode(Set.of(SELF), BENEFICIAL,
                    SelfAccess.DIRECT, Optional.of(new Magnitude(0, 0.35, 0.01, "blocks")), Set.of(), Map.of()))),
            SEAL, new OperationSchema(SEAL, 1, STATE, Map.of("", new Mode(Set.of(PLAYER, MOB), HOSTILE,
                    SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of()))),
            DIRECTION, new OperationSchema(DIRECTION, 1, EVENT, Map.of("", new Mode(Set.of(PROJECTILE), HOSTILE,
                    SelfAccess.DIRECT, Optional.empty(), Set.of(),
                    Map.of("destination", new Field(InputKind.SUBJECT, true, Optional.empty(), Set.of()))))),
            SUPPRESS, OperationSchema.simple(SUPPRESS, STATE, AREA, HOSTILE));

    private record Window(ResourceLocation operation, SubjectRef subject, long until, double value, long sequence) {}

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, MOD_ID);
    private static final Supplier<AttachmentType<Map<UUID, Window>>> WINDOWS =
            ATTACHMENTS.register("hazard_windows", () -> AttachmentType
                    .<Map<UUID, Window>>builder(() -> new LinkedHashMap<>()).build());
    // A client needs only the action deadline. The server always checks the actual source records.
    static final Supplier<AttachmentType<Long>> SEALED_UNTIL =
            ATTACHMENTS.register("hazard_sealed_until", () -> AttachmentType.builder(() -> 0L)
                    .sync(ByteBufCodecs.VAR_LONG).build());
    // Keep the still-unspent UUIDs even across a chunk unload. Never infer death from a failed lookup.
    static final Supplier<AttachmentType<CompoundTag>> LIVE_NAILS =
            ATTACHMENTS.register("live_hazard_nails", () -> AttachmentType.builder(() -> new CompoundTag())
                    .serialize(CompoundTag.CODEC, tag -> !tag.isEmpty()).build());

    static void registerAttachments(IEventBus bus) {
        ATTACHMENTS.register(bus);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static Map<UUID, Window> windows(ServerLevel level) {
        var active = level.getServer().overworld().getExistingDataOrNull(WINDOWS);
        return active == null ? Map.of() : active;
    }

    private static long now(ServerLevel level) {
        return level.getServer().overworld().getGameTime();
    }

    private static SubjectRef.Entity subject(LivingEntity user, SubjectRef.Kind kind) {
        return new SubjectRef.Entity(kind, user.level().dimension().location(), user.getUUID());
    }

    static double spread(ServerLevel level, LivingEntity user) {
        long time = now(level);
        var target = subject(user, SELF);
        Window newest = null;
        for (var window : windows(level).values()) {
            if (window.until > time && window.operation.equals(SPREAD) && window.subject.equals(target)
                    && (newest == null || window.sequence > newest.sequence)) newest = window;
        }
        return newest == null ? -1 : newest.value;
    }

    private static long sealDeadline(ServerLevel level, SubjectRef target) {
        long deadline = 0;
        for (var window : windows(level).values()) {
            if (window.operation.equals(SEAL) && window.subject.equals(target)) deadline = Math.max(deadline, window.until);
        }
        return deadline;
    }

    static boolean isSealed(LivingEntity user) {
        if (user.level() instanceof ServerLevel level) {
            return sealDeadline(level, subject(user, user instanceof Player ? PLAYER : MOB)) > now(level);
        }
        var until = user.getExistingDataOrNull(SEALED_UNTIL);
        return until != null && until > user.level().getGameTime();
    }

    // A seal holds in the dimension it was cast in, and a new body or a new login starts without the client copy.
    public static void reproject(PlayerEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level) projectSeal(level, subject(event.getEntity(), PLAYER));
    }

    private static void projectSeal(ServerLevel level, SubjectRef target) {
        if (!(target instanceof SubjectRef.Entity body)
                || !(level.getEntity(body.entityId()) instanceof Player holder)) return;
        long until = sealDeadline(level, target);
        if (until > now(level)) holder.setData(SEALED_UNTIL, until);
        else holder.removeData(SEALED_UNTIL);
    }

    public static boolean suppressed(ServerLevel level, Vec3 exit) {
        long time = now(level);
        for (var window : windows(level).values()) {
            if (window.until > time && window.operation.equals(SUPPRESS)
                    && window.subject instanceof SubjectRef.Area area
                    && level.dimension().location().equals(area.dimension())
                    && Vec3.atCenterOf(area.origin()).distanceToSqr(exit) <= window.value * window.value) return true;
        }
        return false;
    }

    @Override
    public Collection<OperationSchema> schema() {
        return SCHEMAS.values();
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        var op = request.operationId();
        var schema = SCHEMAS.get(op);
        var level = request.level();
        var target = request.target();
        var tier = request.tier();
        if (schema == null || !HANDLER.equals(request.handlerId()) || request.writer().level() != level
                || !target.dimension().equals(level.dimension().location())
                || !schema.accepts(target.kind(), request.parameters())) return new Refusal(Code.WRONG_TARGET);
        if (!request.writer().isAlive()) return new Refusal(Code.TARGET_LOST);
        if (!tier.allows("")) return new Refusal(Code.TIER_REQUIRED);
        if (tier.number("max_targets", 3) < (op.equals(DIRECTION) ? 3 : 1)) return new Refusal(Code.LIMIT_REACHED);

        var data = new CompoundTag();
        data.putUUID("writer", request.writer().getUUID());
        data.putString("operation", op.toString());
        data.putString("dimension", target.dimension().toString());
        if (op.equals(DIRECTION)) return NailVolley.plan(request, data);

        int cap = op.equals(SUPPRESS) ? 300 : 600;
        long ticks = (long) Math.min(cap, tier.number("duration_ticks", op.equals(SEAL) ? 200 : cap));
        if (ticks <= 0) return new Refusal(Code.LIMIT_REACHED);
        String generation = "native";
        long sequence = 0;
        for (var entry : windows(level).entrySet()) {
            var window = entry.getValue();
            if (window.operation.equals(op) && window.subject.equals(target) && window.until > request.gameTime()
                    && window.sequence > sequence) {
                generation = entry.getKey().toString();
                sequence = window.sequence;
            }
        }
        data.putLong("sequence", sequence + 1);
        if (op.equals(SUPPRESS)) {
            if (request.route() != Route.WORLD || !(target instanceof SubjectRef.Area area)
                    || area.field().isPresent()) return new Refusal(Code.WRONG_TARGET);
            if (!level.isInWorldBounds(area.origin()) || !level.getWorldBorder().isWithinBounds(area.origin())
                    || !level.hasChunkAt(area.origin())) return new Refusal(Code.POSITION_UNSAFE);
            double radius = Math.min(12, tier.number("radius", 8));
            if (radius <= 0) return new Refusal(Code.LIMIT_REACHED);
            data.putLong("origin", area.origin().asLong());
            data.putDouble("value", radius);
        } else if (target instanceof SubjectRef.Entity body) {
            data.putUUID("holder", body.entityId());
            if (op.equals(SPREAD)) {
                if (request.route() != Route.SELF || !body.entityId().equals(request.writer().getUUID())) {
                    return new Refusal(Code.WRONG_TARGET);
                }
                data.putDouble("value", request.parameters().magnitude());
            } else {
                boolean struck = request.route() == Route.MARK && request.evidence().mark().isPresent()
                        || request.route() == Route.CONTACT && request.evidence().contact().isPresent();
                if (!struck || body.entityId().equals(request.writer().getUUID())) return new Refusal(Code.WRONG_TARGET);
                if (!(level.getEntity(body.entityId()) instanceof LivingEntity holder) || !holder.isAlive()) {
                    return new Refusal(Code.TARGET_LOST);
                }
                var held = HazardDrop.held(holder);
                if ((holder instanceof Player) != (body.kind() == PLAYER) || holder instanceof StandEntity
                        || held.isEmpty()) return new Refusal(Code.WRONG_TARGET);
                generation += "/" + (held == holder.getMainHandItem() ? "main/" : "off/")
                        + BuiltInRegistries.ITEM.getKey(held.getItem());
            }
        } else return new Refusal(Code.WRONG_TARGET);
        var participant = new WritePlan.Participant(target, op, generation, OptionalLong.empty());
        return ready(request, ticks, List.of(participant), data);
    }

    static WritePlan.Ready ready(WriteRequest request, long ticks, List<WritePlan.Participant> members, CompoundTag data) {
        var intent = SCHEMAS.get(request.operationId()).modes().get("").intent();
        var terms = new PriceTerms("", 1, 1, Map.of(), intent);
        return new WritePlan.Ready(request.parameters(), ticks, terms, members, Optional.empty(), Optional.empty(), data);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready selected) {
        var request = context.request();
        var fresh = plan(request);
        if (fresh instanceof Refusal refusal) return refusal;
        if (!selected.equals(fresh) || context.gameTime() != request.gameTime()) return new Refusal(Code.TARGET_LOST);
        var data = selected.nativePlan();
        data.putUUID("record", context.recordId());
        if (request.operationId().equals(DIRECTION)) return NailVolley.apply(context, data);
        long until = context.expiresAt().orElse(0);
        if (until <= context.gameTime() || until - context.gameTime() > selected.durationTicks()) {
            return new Refusal(Code.CONFLICT);
        }
        data.putLong("until", until);
        var window = new Window(request.operationId(), request.target(), until,
                data.getDouble("value"), data.getLong("sequence"));
        var active = request.server().overworld().getData(WINDOWS);
        if (active.putIfAbsent(context.recordId(), window) != null) return new Refusal(Code.ALREADY_EXISTS);
        if (window.operation.equals(SEAL)) projectSeal(request.level(), request.target());
        return new Receipt(1, data);
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return process(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return process(context, receipt, false);
    }

    private static RestoreOutcome process(RestoreContext context, Receipt receipt, boolean undo) {
        var data = receipt.data();
        var op = context.operationId();
        var schema = SCHEMAS.get(op);
        if (schema == null || !HANDLER.equals(context.handlerId()) || receipt.version() != 1
                || !data.hasUUID("record") || !data.getUUID("record").equals(context.recordId())
                || !data.hasUUID("writer") || !data.getUUID("writer").equals(context.authorId())
                || !data.getString("operation").equals(op.toString()) || context.participants().isEmpty()) {
            return RestoreOutcome.UNAVAILABLE;
        }
        var member = context.participants().getFirst();
        var target = member.subject();
        if (!data.getString("dimension").equals(target.dimension().toString()) || !member.conflictKey().equals(op)
                || !schema.accepts(target.kind(), context.effective())) return RestoreOutcome.CONFLICT;
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, target.dimension()));
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        if (op.equals(DIRECTION)) return NailVolley.process(level, context, data, undo);

        long until = data.getLong("until");
        double value = data.getDouble("value");
        if (context.participants().size() != 1 || context.expiresAt().orElse(0) != until
                || until <= context.createdAt() || data.getLong("sequence") <= 0
                || target instanceof SubjectRef.Entity body && (!data.hasUUID("holder")
                        || !data.getUUID("holder").equals(body.entityId()))
                || op.equals(SPREAD) && value != context.effective().magnitude()
                || target instanceof SubjectRef.Area area && (!data.contains("origin")
                        || area.origin().asLong() != data.getLong("origin") || !(value > 0 && value <= 12))) {
            return RestoreOutcome.CONFLICT;
        }
        var window = new Window(op, target, until, value, data.getLong("sequence"));
        var active = context.server().overworld().getData(WINDOWS);
        var current = active.get(context.recordId());
        if (current != null && !current.equals(window)) return RestoreOutcome.CONFLICT;
        boolean expired = context.gameTime() >= until;
        if (undo || expired) active.remove(context.recordId());
        else active.put(context.recordId(), window);
        if (op.equals(SEAL)) projectSeal(level, target);
        if (expired || undo && current == null) return RestoreOutcome.FINISHED;
        return undo ? RestoreOutcome.RESTORED : RestoreOutcome.ACTIVE;
    }
}
