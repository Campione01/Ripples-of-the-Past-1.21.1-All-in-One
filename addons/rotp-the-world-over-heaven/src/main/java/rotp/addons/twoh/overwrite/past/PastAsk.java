package rotp.addons.twoh.overwrite.past;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Flag;
import rotp.core.api.overwrite.WriteRequest.RegistryId;
import rotp.core.api.overwrite.WriteRequest.Related;
import rotp.core.api.overwrite.WriteRequest.Text;

/**
 * What somebody wants a past to say, from an order that the host has let through. The being is alive and in the writer's
 * world.
 *
 * @param log an empty one that hangs on nothing when nothing is remembered of the being
 * @param entry null for a line that the game itself shows
 * @param who whom it names: the one that was chosen, or the writer where the option speaks of them
 * @param together also for everybody near who holds the same, or for all of the same sort
 * @param present it is about how the being is now and not about what became of it, see {@link RelationProvider}
 */
record PastAsk(ServerPlayer writer, LivingEntity being, PastLog log, PastSubject subject, @Nullable PastEntry entry, PastOption option,
        @Nullable LivingEntity who, @Nullable ResourceLocation block, @Nullable ResourceLocation effect, String name, boolean together,
        long now, boolean present) {
    static PastAsk read(WriteRequest request) throws PastRefusal {
        var inputs = request.parameters().inputs();
        PastOption option = PastOption.of(request.parameters().option());
        PastSubject subject = inputs.get(PastOption.LINE) instanceof Text line ? PastSubject.parse(line.value()) : null;
        LivingEntity being = find(request, request.target());
        if (option == null || subject == null || being == null) throw new PastRefusal(Code.WRONG_TARGET);

        PastLog log = PastLogs.of(being);
        if (log == null) log = new PastLog();
        log.forgetUndone(request.server());
        PastEntry entry = subject.key() == 0 ? null : log.entry(subject.key());
        if (subject.key() != 0 && (entry == null || entry.kind() != option.kind())
                || entry == null && !option.isOf(subject.live())) throw new PastRefusal(Code.WRONG_TARGET);
        if (entry != null && entry.undoneBy().isPresent()) throw new PastRefusal(Why.NO_LONGER_HOLDS);

        LivingEntity who = option.asks() == Asks.YOU ? request.writer()
                : option.asksWho() && inputs.get(PastOption.WHO) instanceof Related related ? find(request, related.subject()) : null;
        if (option.asksWho() && (who == null || who == being) || option.asks() == Asks.PLAYER && !(who instanceof Player)) {
            throw new PastRefusal(Code.WRONG_TARGET);
        }
        return new PastAsk(request.writer(), being, log, subject, entry, option, who,
                inputs.get(PastOption.BLOCK) instanceof RegistryId block ? block.id() : null,
                inputs.get(PastOption.EFFECT) instanceof RegistryId effect ? effect.id() : null,
                inputs.get(PastOption.NAME) instanceof Text name ? name.value().strip() : "",
                inputs.get(PastOption.TOGETHER) instanceof Flag flag && flag.value(), PastWatch.now(being),
                request.operationId().equals(RelationProvider.RELATION));
    }

    @Nullable
    private static LivingEntity find(WriteRequest request, SubjectRef subject) {
        if (!(subject instanceof SubjectRef.Entity ref)) return null;
        LivingEntity being = PastBeing.find(request.server(), ref.entityId());
        return being != null && being.level() == request.level() ? being : null;
    }

    /** The same asked of somebody else who is after the same one: for the hunt in their own past, or for the grudge they hold. */
    PastAsk of(Mob other, UUID foe) {
        PastLog its = PastLogs.of(other);
        PastEntry hunt = its == null ? null : its.newest(line -> line.kind() == PastKind.CHASE && line.by(foe) && line.undoneBy().isEmpty());
        PastOption said = hunt != null ? who == null ? PastOption.CHASE_NEVER : PastOption.CHASE_OTHER
                : who == null ? PastOption.GRUDGE_NEVER : PastOption.GRUDGE_OTHER;
        return new PastAsk(writer, other, its == null ? new PastLog() : its,
                hunt != null ? PastSubject.entry(hunt.key()) : PastSubject.Live.GRUDGE.subject(), hunt, said, who, block, effect, name, false, now,
                false);
    }

    /** The same asked of somebody else as they are now. */
    PastAsk alike(Mob other) {
        PastLog its = PastLogs.of(other);
        return new PastAsk(writer, other, its == null ? new PastLog() : its, subject, null, option, who, block, effect, name, false, now, true);
    }

    /** The same asked of another entry of the same past, or of somebody else's. */
    PastAsk of(LivingEntity other, PastEntry line) {
        return new PastAsk(writer, other, other == being ? log : PastLogs.orNew(other), PastSubject.entry(line.key()), line, option, who,
                block, effect, name, false, now, false);
    }

    boolean own() {
        return being == writer;
    }

    /** What the line says from now on, for the plan to fill in. */
    PastFact fact() {
        return option.fact();
    }

    /** By how much its age makes it dearer. */
    double ageFactor() {
        return entry == null || entry.kind().isAgeless() ? 1 : PastRules.current().age().factor(now - entry.until());
    }

    /** Whether the same has happened to it again since. */
    boolean isOutdone() {
        return entry != null && log.isOutdone(entry);
    }

    /** What a rewrite says of this line already. */
    @Nullable
    PastRewrite standing() {
        return log.rewriteOf(subject);
    }

    /** Whom the line names by now. */
    Optional<UUID> named() {
        PastRewrite standing = standing();
        return standing == null ? otherId() : standing.now().who().map(PastBeing::id);
    }

    /** Who is said to have done it by now, or did it when nobody wrote anything else. */
    Optional<UUID> heldAgainst() {
        return named().or(this::otherId);
    }

    /** Null while the line still says what happened. */
    @Nullable
    PastOption standingOption() {
        PastRewrite standing = standing();
        return standing == null ? null : PastOption.of(standing.now().form());
    }

    /** The other being of the entry while it can be found in this world. */
    LivingEntity other() throws PastRefusal {
        LivingEntity other = entry == null || entry.other().isEmpty() ? null : entry.other().get().find(writer.server);
        if (other == null || other.level() != being.level()) throw new PastRefusal(Why.GONE);
        return other;
    }

    Optional<UUID> otherId() {
        return entry == null ? Optional.empty() : entry.other().map(PastBeing::id);
    }
}
