package rotp.addons.chocolatedisco;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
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

/** One write binds the exact manifestations found by the host-authorized selection. */
final class GridProvider implements OverwriteProvider {
    static final ResourceLocation HANDLER = id("grid");
    private static final ResourceLocation EXPAND = id("sbr/choco_grid_expand");
    private static final ResourceLocation SCRAMBLE = id("sbr/choco_grid_scramble");
    private static final ResourceLocation FIELD = id("sbr/spatial_grid_override");
    private static final ResourceLocation DUMP = id("sbr/dump_destination");
    private static final OperationSchema.Field SUBJECT = new OperationSchema.Field(
            OperationSchema.InputKind.SUBJECT, true, Optional.empty(), Set.of());
    private static final OperationSchema.Mode BENEFIT = benefit(Map.of());
    private static final OperationSchema.Mode PLAYER = hostile(Kind.PLAYER, Map.of());
    private static final OperationSchema.Mode POINT = hostile(Kind.AREA, Map.of("destination", SUBJECT));
    private static final Map<ResourceLocation, OperationSchema> SCHEMAS = Map.of(
            EXPAND, schema(EXPAND, Map.of("expand", BENEFIT, "economy", BENEFIT,
                    "transfer", benefit(Map.of("mob", SUBJECT, "destination", SUBJECT)))),
            SCRAMBLE, schema(SCRAMBLE, Map.of("scramble", PLAYER, "lock", PLAYER)),
            FIELD, schema(FIELD, Map.of("suppress", hostile(Kind.AREA, Map.of()), "redirect", POINT)),
            DUMP, schema(DUMP, Map.of("", POINT)));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ChocolateDiscoAddon.MOD_ID, path);
    }

    private static OperationSchema.Mode benefit(Map<String, OperationSchema.Field> fields) {
        return new OperationSchema.Mode(Set.of(Kind.SELF, Kind.PLAYER), Intent.BENEFICIAL, SelfAccess.DIRECT,
                Optional.empty(), Set.of(), fields);
    }

    private static OperationSchema.Mode hostile(Kind target, Map<String, OperationSchema.Field> fields) {
        return new OperationSchema.Mode(Set.of(target), Intent.HOSTILE, SelfAccess.DIRECT,
                Optional.empty(), Set.of(), fields);
    }

    private static OperationSchema schema(ResourceLocation id, Map<String, OperationSchema.Mode> modes) {
        return new OperationSchema(id, 1, OperationSchema.Kind.STATE, modes);
    }

    @Override public Collection<OperationSchema> schema() { return SCHEMAS.values(); }

    static String mode(WriteRequest request) {
        return request.operationId().equals(DUMP) ? "dump" : request.parameters().option();
    }

    private static int radius(WriteRequest request) {
        if (request.operationId().equals(DUMP)) return 8;
        return request.tier().unrestricted() || request.tier().number("radius", 8) >= 12 ? 12 : 8;
    }

    private static int extra(WriteRequest request) {
        return request.tier().unrestricted() || request.tier().number("expansion", 2) >= 4 ? 4 : 2;
    }

    private static int duration(WriteRequest request, String mode) {
        int base = switch (mode) {
            case "expand", "economy" -> 1200;
            case "lock" -> 200;
            case "scramble" -> 300;
            case "redirect", "suppress" -> 900;
            default -> 0;
        };
        int max = switch (mode) {
            case "expand", "economy" -> 2400;
            case "lock", "scramble" -> 900;
            case "redirect", "suppress" -> 1800;
            default -> 0;
        };
        String field = mode.equals("lock") ? "lock_ticks" : "duration_ticks";
        return request.tier().unrestricted() ? max : Math.min(max, (int) request.tier().number(field, base));
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        OperationSchema schema = SCHEMAS.get(request.operationId());
        var target = request.target();
        if (schema == null || !HANDLER.equals(request.handlerId()) || request.writer().level() != request.level()
                || request.parameters().permanent()
                || !target.dimension().equals(request.level().dimension().location())
                || !schema.accepts(target.kind(), request.parameters())) return new Refusal(Code.WRONG_TARGET);
        String mode = mode(request);
        if (!request.tier().allows(request.parameters().option())) return new Refusal(Code.PART_REQUIRED);
        List<LivingEntity> owners;
        if (target instanceof SubjectRef.Entity body) {
            if (!(request.level().getEntity(body.entityId()) instanceof ServerPlayer user) || !user.isAlive()) {
                return new Refusal(Code.OFFLINE);
            }
            if (body.kind() == Kind.SELF) {
                if (user != request.writer()) return new Refusal(Code.WRONG_TARGET);
            }
            else if (user == request.writer() || (request.route() != WriteRequest.Route.CONTACT
                    && request.route() != WriteRequest.Route.MARK)) return new Refusal(Code.WRONG_TARGET);
            owners = List.of(user);
        }
        else if (target instanceof SubjectRef.Area area && request.route() == WriteRequest.Route.WORLD) {
            Vec3 center = area.origin().getCenter();
            int radius = radius(request);
            boolean dumping = mode.equals("dump");
            owners = request.level().getEntitiesOfClass(LivingEntity.class, new AABB(area.origin()).inflate(radius),
                    e -> e.isAlive() && e.distanceToSqr(center) <= radius * radius && eligible(e, dumping))
                    .stream().sorted(Comparator.comparingDouble((LivingEntity e) -> e.distanceToSqr(center))
                            .thenComparing(LivingEntity::getUUID)).limit(dumping ? 1 : 4).toList();
        }
        else return new Refusal(Code.WRONG_TARGET);
        if (owners.isEmpty()) return new Refusal(Code.TARGET_LOST);

        var nativePlan = new CompoundTag();
        if (request.parameters().inputs().get("destination") instanceof WriteRequest.Related point) {
            if (!(point.subject() instanceof SubjectRef.Area pos) || !target.dimension().equals(pos.dimension())) {
                return new Refusal(Code.WRONG_TARGET);
            }
            if (target instanceof SubjectRef.Area area && area.origin().distSqr(pos.origin()) > radius(request) * radius(request)) {
                return new Refusal(Code.OUT_OF_REACH);
            }
            if (!GridTransfer.ground(request.level(), pos.origin())) return new Refusal(Code.POSITION_UNSAFE);
            nativePlan.putLong("Destination", pos.origin().asLong());
        }
        var participants = new ArrayList<WritePlan.Participant>();
        var list = new ListTag();
        for (LivingEntity owner : owners) {
            DiscoGrid grid = DiscoView.grid(owner);
            if (grid == null) return new Refusal(Code.NOT_OWNED);
            var writes = grid.writes;
            var entry = new CompoundTag();
            entry.putUUID("User", owner.getUUID());
            entry.putUUID("Grid", writes.generation());
            String generation = writes.generation().toString();
            if (writes.has(mode)) {
                entry.putUUID("Prior", writes.get(mode).record());
                generation += "/" + writes.get(mode).record();
            }
            if (mode.equals("dump")) {
                entry.putUUID("Volley", writes.pending());
                generation += "/" + writes.pending();
            }
            list.add(entry);
            var subject = target instanceof SubjectRef.Entity ? target : new SubjectRef.Entity(
                    owner instanceof ServerPlayer ? Kind.PLAYER : Kind.MOB, target.dimension(), owner.getUUID());
            participants.add(new WritePlan.Participant(subject, id("grid/" + mode), generation, OptionalLong.empty()));
        }
        nativePlan.put("Grids", list);
        if (mode.equals("transfer")) {
            Refusal failure = GridTransfer.prepare(request, owners.getFirst(), participants, nativePlan);
            if (failure != null) return failure;
        }
        var price = new PriceTerms(request.parameters().option(), 1, 1, Map.of(),
                schema.modes().get(request.parameters().option()).intent());
        return new WritePlan.Ready(request.parameters(), duration(request, mode), price, participants,
                Optional.empty(), Optional.empty(), nativePlan);
    }

    private static boolean eligible(LivingEntity entity, boolean dumping) {
        DiscoGrid grid = DiscoView.grid(entity);
        return grid != null && (!dumping || grid.writes.pending() != null);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready quoted) {
        var request = context.request();
        var checked = plan(request);
        if (checked instanceof Refusal failure) return failure;
        var fresh = (WritePlan.Ready) checked;
        if (!fresh.effective().equals(quoted.effective()) || !fresh.nativePlan().equals(quoted.nativePlan())) {
            return new Refusal(Code.TARGET_LOST);
        }
        String mode = mode(request);
        CompoundTag data = fresh.nativePlan();
        data.putString("Mode", mode);
        data.putString("Dimension", request.target().dimension().toString());
        data.putUUID("Record", context.recordId());
        if (mode.equals("transfer")) return GridTransfer.apply(context, data);
        var owners = data.getList("Grids", Tag.TAG_COMPOUND);
        BlockPos destination = data.contains("Destination") ? BlockPos.of(data.getLong("Destination")) : null;
        int extra = mode.equals("expand") ? extra(request) : 0;
        for (int i = 0; i < owners.size(); i++) {
            var entry = owners.getCompound(i);
            var grid = grid(request.level(), entry);
            long until = context.expiresAt().orElse(fresh.durationTicks() == 0 ? Long.MAX_VALUE
                    : context.gameTime() + fresh.durationTicks());
            var duration = quoted.participants().get(i).durationTicks();
            if (duration.isPresent()) until = Math.min(until, context.gameTime() + duration.getAsLong());
            grid.writes.put(new GridWrites.Change(mode, context.recordId(), until, extra, destination));
        }
        for (int i = 0; i < owners.size(); i++) grid(request.level(), owners.getCompound(i)).refreshWrites();
        return new Receipt(1, data);
    }

    @Nullable
    private static DiscoGrid grid(ServerLevel level, CompoundTag entry) {
        return level.getEntity(entry.getUUID("User")) instanceof LivingEntity owner ? DiscoView.grid(owner) : null;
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
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        var data = receipt.data();
        if (!context.recordId().equals(data.getUUID("Record"))) return RestoreOutcome.CONFLICT;
        String mode = data.getString("Mode");
        var dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(data.getString("Dimension")));
        ServerLevel level = context.server().getLevel(dimension);
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        if (mode.equals("transfer")) return GridTransfer.resolve(level, context, data, undo);
        var owners = data.getList("Grids", Tag.TAG_COMPOUND);
        List<DiscoGrid> live = new ArrayList<>();
        boolean superseded = false;
        boolean absent = false;
        for (int i = 0; i < owners.size(); i++) {
            var entry = owners.getCompound(i);
            if (level.getEntity(entry.getUUID("User")) == null) {
                absent = true;
                continue;
            }
            var grid = grid(level, entry);
            if (grid == null) continue;
            if (!grid.writes.generation().equals(entry.getUUID("Grid"))) {
                superseded = true;
            }
            else if (grid.writes.owns(context.recordId(), mode)) live.add(grid);
        }
        if (!undo) {
            if (!live.isEmpty()) return RestoreOutcome.ACTIVE;
            if (absent) return RestoreOutcome.UNAVAILABLE;
            return superseded ? RestoreOutcome.SUPERSEDED : RestoreOutcome.FINISHED;
        }
        // An absent participant keeps the record pending. The present ones are released now.
        for (var grid : live) grid.writes.clear(context.recordId());
        for (var grid : live) grid.refreshWrites();
        if (absent) return RestoreOutcome.UNAVAILABLE;
        if (!live.isEmpty()) return RestoreOutcome.RESTORED;
        return superseded ? RestoreOutcome.SUPERSEDED : RestoreOutcome.FINISHED;
    }
}
