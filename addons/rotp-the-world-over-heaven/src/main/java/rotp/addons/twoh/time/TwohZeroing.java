package rotp.addons.twoh.time;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import java.util.function.Function;
import java.util.function.Predicate;


import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;

/** Applies the TWOH consequences of a completed native Return to Zero. */
public final class TwohZeroing {
    private TwohZeroing() {}

    /**
     * Bound by the add-on when the corresponding services are available. The record stores
     * return counts by writer and the released skills and realm return their caster IDs.
     */
    public record Hooks(
            Function<ZeroingEvent, Map<UUID, Integer>> zeroMarks,
            Function<ZeroingEvent, Set<UUID>> zeroReleasedSkills,
            Function<ServerPlayer, Optional<UUID>> escapeFormingRealm,
            Predicate<LivingEntity> isZeroingSealed,
            Function<ServerPlayer, Map<UUID, Integer>> restoreOtherSelfRecords,
            BiConsumer<ZeroingEvent, Map<UUID, Outcome>> publishZeroing) {
        public Hooks {
            Objects.requireNonNull(zeroMarks);
            Objects.requireNonNull(zeroReleasedSkills);
            Objects.requireNonNull(escapeFormingRealm);
            Objects.requireNonNull(isZeroingSealed);
            Objects.requireNonNull(restoreOtherSelfRecords);
            Objects.requireNonNull(publishZeroing);
        }
    }

    public record Outcome(int marks, boolean releasedSkills, boolean escapedRealm, int restoredRecords) {
        private Outcome combine(Outcome other) {
            return new Outcome(marks + other.marks, releasedSkills || other.releasedSkills,
                    escapedRealm || other.escapedRealm, restoredRecords + other.restoredRecords);
        }
    }

    private static Hooks bound;

    public static void register(Hooks hooks) {
        bound = Objects.requireNonNull(hooks);
        ZeroingContest.register();
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ZeroingStartEvent.class, event -> {
            if (leavesSomething(event)) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(ZeroingStartEvent.class, event ->
                takeBackSince(event.getLevel(), event.getRegion(), whoGoesBack(event), event.getRewindPoint(), event.getUser()));
        NeoForge.EVENT_BUS.addListener(ZeroingEvent.class, event -> onZeroing(event, hooks));
    }

    /**
     * Whether a Return to Zero would leave something as it is on account of The World Over Heaven; then it does not begin at
     * all. That is so if one of those who would go back is in an open Dark Dimension, or has this Stand and no fewer parts of
     * the Corpse than Requiem's user, and if something stands that somebody with no fewer parts has written since the moment.
     * It only asks.
     */
    private static boolean leavesSomething(ZeroingStartEvent event) {
        LivingEntity requiem = event.getUser();
        MinecraftServer server = event.getLevel().getServer();
        var known = new HashMap<UUID, Boolean>();
        Predicate<UUID> withstands = writer -> known.computeIfAbsent(writer, id -> !ZeroingContest.mayTakeBack(requiem, id));
        if (event.getBeingsAway().stream().anyMatch(being -> being instanceof LivingEntity && isInOpenRealm(being))) return true;
        for (UUID id : event.getPlayers()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && isInOpenRealm(player) || isLeftAlone(server, id, player) && withstands.test(id)) return true;
        }
        ServerLevel level = event.getLevel();
        long moment = event.getRewindPoint();
        var beings = whoGoesBack(event);
        return TwohOperatorOverwrites.isWrittenSince(level, event.getRegion(), beings, moment, withstands)
                || TwohRewindJournal.isTouchedSince(level, event.getRegion(), beings, moment, withstands);
    }

    /** Those whom the event names. Whoever else goes back is in the region. */
    private static Set<UUID> whoGoesBack(ZeroingStartEvent event) {
        var beings = new HashSet<>(event.getPlayers());
        event.getBeingsAway().forEach(being -> beings.add(being.getUUID()));
        return beings;
    }

    /** Whether no rewind takes this player back because he has The World Over Heaven, as {@link TwohTimeImmunity} answers. */
    private static boolean isLeftAlone(MinecraftServer server, UUID id, @Nullable ServerPlayer player) {
        return player != null ? TwohTimeImmunity.isImmuneHolder(player)
                : TwohConfig.enabled() && TwohConfig.timeImmunity() && UsersAway.has(server, id);
    }

    private static boolean isInOpenRealm(Entity being) {
        return being.level() instanceof ServerLevel level && RealmService.isOpen(level, being.position());
    }

    /** As {@link #takeBackSince(ServerLevel, AABB, Set, long, LivingEntity)}, with nobody who goes back from outside the region. */
    public static Map<UUID, Integer> takeBackSince(ServerLevel level, AABB region, long momentGameTime, LivingEntity requiem) {
        return takeBackSince(level, region, Set.of(), momentGameTime, requiem);
    }

    /**
     * Takes back what writers with fewer parts of the Corpse than Requiem's user have written in the region since a moment, and
     * tells them. It changes the world at once: call it once nothing refuses the Return to Zero any more, before it plans what
     * goes back. Server thread.
     *
     * @param beings         on whom it is taken back wherever they are
     * @param momentGameTime the moment he returns to, in ticks
     * @return how many writes of each author have ended; empty if there was nothing or his zeroing does nothing here
     */
    public static Map<UUID, Integer> takeBackSince(ServerLevel level, AABB region, Set<UUID> beings, long momentGameTime,
            LivingEntity requiem) {
        if (doesNothing(requiem, level, bound)) return Map.of();
        // An undo can give somebody parts of the Corpse back. That does not change who had how many when he returned to zero.
        var standings = new HashMap<UUID, ZeroingContest.Standing>();
        var ended = TwohOperatorOverwrites.takeBackSince(level, region, beings, momentGameTime, writer ->
                standings.computeIfAbsent(writer, id -> ZeroingContest.of(id, requiem)) == ZeroingContest.Standing.LESS);
        if (!ended.isEmpty()) {
            var outcomes = new LinkedHashMap<UUID, Outcome>();
            ended.forEach((author, count) -> outcomes.put(author, new Outcome(0, false, false, count)));
            bound.publishZeroing().accept(new ZeroingEvent(requiem, level, region, false), outcomes);
        }
        return ended;
    }

    private static boolean doesNothing(LivingEntity user, ServerLevel level, Hooks hooks) {
        return user.level() != level || level.dimension().equals(TwohRealm.DIMENSION)
                || !TwohConfig.enabled() || !WorldStateExemptions.isExempt(user) || hooks.isZeroingSealed().test(user);
    }

    static void onZeroing(ZeroingEvent event, Hooks hooks) {
        LivingEntity user = event.getUser();
        if (doesNothing(user, event.getLevel(), hooks)) {
            return;
        }

        Map<UUID, Outcome> outcomes = new LinkedHashMap<>();
        hooks.zeroMarks().apply(event).forEach((author, count) ->
                outcomes.merge(author, new Outcome(count, false, false, 0), Outcome::combine));
        for (UUID author : hooks.zeroReleasedSkills().apply(event)) {
            outcomes.merge(author, new Outcome(0, true, false, 0), Outcome::combine);
        }
        if (!event.isAutomatic() && user instanceof ServerPlayer player) {
            hooks.escapeFormingRealm().apply(player).ifPresent(author ->
                    outcomes.merge(author, new Outcome(0, false, true, 0), Outcome::combine));
        }

        if (!event.isAutomatic()) {
            restoreLivingRecords(user, outcomes);
            if (user instanceof ServerPlayer player) {
                hooks.restoreOtherSelfRecords().apply(player).forEach((author, count) ->
                        outcomes.merge(author, new Outcome(0, false, false, count), Outcome::combine));
            }
        }

        if (!outcomes.isEmpty()) {
            hooks.publishZeroing().accept(event, Map.copyOf(outcomes));
        }
    }

    private static void restoreLivingRecords(LivingEntity user, Map<UUID, Outcome> outcomes) {
        for (var record : OverwriteStates.records(user)) {
            if (ZeroingContest.mayTakeBack(user, record.author()) && !StandOverwrites.isZeroingBlockingRecord(user, record)
                    && OverwriteStates.restore(user, record.id())) {
                outcomes.merge(record.author(), new Outcome(0, false, false, 1), Outcome::combine);
            }
        }
    }
}
