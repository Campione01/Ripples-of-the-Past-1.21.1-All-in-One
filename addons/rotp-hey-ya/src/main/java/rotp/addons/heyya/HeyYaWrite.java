package rotp.addons.heyya;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Server-only adapter. A quote never creates an attachment or keeps a live target. */
abstract class HeyYaWrite implements OverwriteProvider {
    final String path;
    final ResourceLocation handler;
    final ResourceLocation operation;
    private final OperationSchema schema;

    static void register() {
        if (!RotpAddonApi.supportsAbi(1) || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OVERWRITE_PROVIDERS_V1)) {
            throw new IllegalStateException("Hey Ya! requires overwrite providers v1");
        }
        for (HeyYaWrite write : List.of(new FortuneWrites(false), new FortuneWrites(true),
                new MobLuckWrite(), new FortuneField(), new WindowWrites("cheer_window"),
                new AdviceWrites("private_foresight"), new WindowWrites("lucky_break"),
                new DetourWrite(), new AdviceWrites("borrowed_cheer"))) {
            OverwriteProviders.register(HeyYaMod.MOD_ID, write.handler, write);
        }
    }

    HeyYaWrite(String path, Set<SubjectRef.Kind> targets, Map<String, OperationSchema.Intent> modes) {
        this(path, modes.entrySet().stream().collect(java.util.stream.Collectors.toMap(
                Map.Entry::getKey, entry -> mode(targets, entry.getValue(), OperationSchema.SelfAccess.DIRECT))));
    }

    HeyYaWrite(String path, Map<String, OperationSchema.Mode> modes) {
        this.path = path;
        handler = HeyYaMod.id(path);
        operation = HeyYaMod.id("sbr/" + path);
        schema = new OperationSchema(operation, 1, OperationSchema.Kind.STATE, modes);
    }

    static OperationSchema.Mode mode(Set<SubjectRef.Kind> targets, OperationSchema.Intent intent,
            OperationSchema.SelfAccess access) {
        return new OperationSchema.Mode(targets, intent, access, Optional.empty(), Set.of(), Map.of());
    }

    @Override public final Collection<OperationSchema> schema() { return List.of(schema); }

    @Override public final WritePlan plan(WriteRequest r) {
        if (!handler.equals(r.handlerId()) || !operation.equals(r.operationId())
                || !schema.accepts(r.target().kind(), r.parameters())) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (!r.target().dimension().equals(r.level().dimension().location())) return new Refusal(Refusal.Code.TARGET_LOST);
        if (!r.tier().allows(r.parameters().option())) return new Refusal(Refusal.Code.PART_REQUIRED);
        if (r.target() instanceof SubjectRef.Area) return prepare(r, null);
        LivingEntity target = entity(r);
        if (target == null || !target.isAlive()) return new Refusal(Refusal.Code.TARGET_LOST);
        boolean matches = switch (r.target().kind()) {
            case SELF -> target == r.writer();
            case PLAYER -> target instanceof ServerPlayer && target != r.writer();
            case MOB -> target instanceof Mob;
            default -> false;
        };
        return matches ? prepare(r, target) : new Refusal(Refusal.Code.WRONG_TARGET);
    }

    private static LivingEntity entity(WriteRequest r) {
        if (r.target() instanceof SubjectRef.Entity ref
                && r.level().getEntity(ref.entityId()) instanceof LivingEntity living) return living;
        return null;
    }

    @Override public final ApplyResult apply(ApplyContext ctx, WritePlan.Ready ready) {
        WritePlan fresh = plan(ctx.request());
        if (fresh instanceof Refusal refusal) return refusal;
        // The host can shorten the duration of individual resistant participants after the quote.
        var nativePlan = (WritePlan.Ready) fresh;
        if (!nativePlan.nativePlan().equals(ready.nativePlan()) || !nativePlan.effective().equals(ready.effective())
                || nativePlan.participants().size() != ready.participants().size()) return new Refusal(Refusal.Code.CONFLICT);
        for (int i = 0; i < ready.participants().size(); i++) {
            var member = ready.participants().get(i);
            var current = nativePlan.participants().get(i);
            if (!current.subject().equals(member.subject()) || !current.conflictKey().equals(member.conflictKey())
                    || !current.generation().equals(member.generation())) return new Refusal(Refusal.Code.CONFLICT);
        }
        return commit(ctx, ready, entity(ctx.request()));
    }

    abstract WritePlan prepare(WriteRequest r, LivingEntity target);
    abstract ApplyResult commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity target);

    WritePlan.Ready ready(WriteRequest r, long ticks, String generation, CompoundTag nativePlan) {
        var participant = new WritePlan.Participant(r.target(), handler, generation, OptionalLong.empty());
        return ready(r, ticks, List.of(participant), 1, nativePlan);
    }

    WritePlan.Ready ready(WriteRequest r, long ticks, List<WritePlan.Participant> participants,
            int units, CompoundTag nativePlan) {
        var option = r.parameters().option();
        var price = new PriceTerms(option, units, 1, Map.of(), schema.modes().get(option).intent());
        return new WritePlan.Ready(r.parameters(), ticks, price, participants, Optional.empty(),
                Optional.of(new OperationSchema.Label("overwrite.rotp_twoh.op.rotp_heyya.sbr/" + path
                        + ".option." + option, List.of())), nativePlan);
    }

    static Receipt receipt(ApplyContext ctx, CompoundTag data) {
        CompoundTag tag = data.copy();
        tag.putUUID("Record", ctx.recordId());
        if (ctx.request().target() instanceof SubjectRef.Entity ref) tag.putUUID("Target", ref.entityId());
        return new Receipt(1, tag);
    }

    static LivingEntity resolve(MinecraftServer server, UUID id) {
        for (var level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity living) return living;
        }
        return null;
    }

    static CompoundTag data(LivingEntity entity) {
        return entity.getData(HeyYaMod.WRITES);
    }

    static CompoundTag peek(LivingEntity entity) {
        var tag = entity.getExistingDataOrNull(HeyYaMod.WRITES);
        return tag == null ? new CompoundTag() : tag;
    }
}
