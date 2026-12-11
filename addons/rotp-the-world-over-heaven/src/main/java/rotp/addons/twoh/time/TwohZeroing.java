package rotp.addons.twoh.time;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;

/** Applies the TWOH consequences of a completed native Return to Zero. */
public final class TwohZeroing {
    private TwohZeroing() {}

    /**
     * Bound by the add-on when the corresponding services are available. The record stores
     * return counts by writer and the released skills and realm return their caster IDs.
     */
    public record Hooks(
            Function<ZeroingEvent, Map<UUID, Integer>> zeroMarks,
            BiFunction<ServerLevel, AABB, Set<UUID>> zeroReleasedSkills,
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

    public static void register(Hooks hooks) {
        Objects.requireNonNull(hooks);
        NeoForge.EVENT_BUS.addListener(ZeroingEvent.class, event -> onZeroing(event, hooks));
    }

    static void onZeroing(ZeroingEvent event, Hooks hooks) {
        LivingEntity user = event.getUser();
        if (!TwohConfig.enabled() || !WorldStateExemptions.isExempt(user) || hooks.isZeroingSealed().test(user)) {
            return;
        }

        Map<UUID, Outcome> outcomes = new LinkedHashMap<>();
        hooks.zeroMarks().apply(event).forEach((author, count) ->
                outcomes.merge(author, new Outcome(count, false, false, 0), Outcome::combine));
        for (UUID author : hooks.zeroReleasedSkills().apply(event.getLevel(), event.getRegion())) {
            outcomes.merge(author, new Outcome(0, true, false, 0), Outcome::combine);
        }
        if (user instanceof ServerPlayer player) {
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
            if (!StandOverwrites.isZeroingBlockingRecord(user, record) && OverwriteStates.restore(user, record.id())) {
                outcomes.merge(record.author(), new Outcome(0, false, false, 1), Outcome::combine);
            }
        }
    }
}
