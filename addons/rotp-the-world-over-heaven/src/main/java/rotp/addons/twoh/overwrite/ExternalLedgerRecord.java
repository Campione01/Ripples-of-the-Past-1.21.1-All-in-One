package rotp.addons.twoh.overwrite;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.OverwriteStates.RealmBinding;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreContext.Reason;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan.Participant;
import rotp.core.api.overwrite.WriteRequest.Parameters;

/** The server's durable half of a native write. A receipt always belongs to the whole group. */
record ExternalLedgerRecord(UUID id, UUID author, String authorName, ResourceLocation operation,
        ResourceLocation handler, Intent intent, long paid, Label label, SubjectRef target, BlockPos anchor,
        Parameters effective, List<Participant> participants, long created, OptionalLong expires,
        Optional<UUID> session, Receipt receipt, @Nullable StateRecord suspended, Set<UUID> covered) {

    ExternalLedgerRecord {
        participants = List.copyOf(participants);
        covered = Set.copyOf(covered);
        if (participants.isEmpty() || paid < 0) throw new IllegalArgumentException("Invalid external write");
    }

    RestoreContext context(MinecraftServer server, long now, @Nullable ServerPlayer actor, Reason reason) {
        return new RestoreContext(server, id, author, operation, handler, effective, participants,
                Optional.ofNullable(suspended).map(StateRecord::id), created, expires, session, now,
                Optional.ofNullable(actor), reason);
    }

    /** This write after the game has made {@code body} of {@code former}, which is one of those it was written on. */
    ExternalLedgerRecord turned(LivingEntity former, LivingEntity body, Receipt next) {
        var dimension = former.level().dimension().location();
        UnaryOperator<SubjectRef> turn = subject -> entities(subject).findFirst().filter(former.getUUID()::equals).isEmpty() ? subject
                : switch (subject) {
                    case SubjectRef.Entity entity -> new SubjectRef.Entity(entity.kind(), dimension, body.getUUID());
                    case SubjectRef.Item item -> new SubjectRef.Item(item.kind(), dimension, body.getUUID(), item.location(),
                            item.itemId(), item.nativeId());
                    case SubjectRef.Stand stand -> new SubjectRef.Stand(dimension, body.getUUID(), stand.standId(), stand.slot(),
                            stand.manifestation(), stand.action());
                    case SubjectRef.Area area -> area;
                };
        var subject = turn.apply(target);
        return new ExternalLedgerRecord(id, author, authorName, operation, handler, intent, paid, label, subject,
                subject.equals(target) ? anchor : former.blockPosition(), effective, participants.stream().map(part ->
                        new Participant(turn.apply(part.subject()), part.conflictKey(), part.generation(), part.durationTicks())).toList(),
                created, expires, session, next, suspended, covered);
    }

    static Stream<UUID> entities(SubjectRef ref) {
        return switch (ref) {
            case SubjectRef.Entity entity -> Stream.of(entity.entityId());
            case SubjectRef.Item item -> Stream.of(item.holder());
            case SubjectRef.Stand stand -> Stream.concat(Stream.of(stand.userId()), stand.manifestation().stream());
            case SubjectRef.Area ignored -> Stream.empty();
        };
    }

    Set<UUID> entities() {
        var result = new HashSet<UUID>();
        for (var part : participants) entities(part.subject()).forEach(result::add);
        return result;
    }

    AuthoredRecord authored() {
        // This projection is never encoded into the entity-only SavedData collection.
        return new AuthoredRecord(id, author, operation, entities(target).findFirst().orElse(null),
                label.component(), target.dimension(), anchor, created);
    }

    AuthoredRecord suspendedRow() {
        return new AuthoredRecord(suspended.id(), suspended.author(), suspended.operation(), suspended.target(),
                label.component(), target.dimension(), anchor, suspended.createdGameTime());
    }

    long deadline(Participant part) {
        if (part.durationTicks().isEmpty()) return expires.orElse(0);
        long ticks = part.durationTicks().getAsLong();
        if (ticks == 0) return 0;
        return created > Long.MAX_VALUE - ticks ? Long.MAX_VALUE : created + ticks;
    }

    /** One row per participant entity even when two slots or links refer to the same holder. */
    @Nullable StateRecord projection(UUID entityId, long now) {
        long until = -1;
        for (var part : participants) {
            if (entities(part.subject()).noneMatch(entityId::equals)) continue;
            long end = deadline(part);
            if (end == 0) {
                until = 0;
                break;
            }
            if (end > now || end == expires.orElse(0)) until = Math.max(until, end);
        }
        if (until < 0) return null;
        return new StateRecord(id, author, authorName, operation, Handler.EXTERNAL, effective.option(),
                effective.magnitude(), entityId, created, paid, intent == Intent.HOSTILE, List.of(), until, 0,
                session.map(value -> new RealmBinding(value, List.of())).orElse(null));
    }
}
