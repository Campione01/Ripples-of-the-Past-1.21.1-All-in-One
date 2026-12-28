package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.logging.LogUtils;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.state.GerRtzPresentations.PendingEndSound;
import rotp.addons.ger.state.GerRtzTimeStops.ReachedTimes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The second use, in one go at the end of its tick. Others are asked first and take back what they keep records of
 * ({@link ZeroingStartEvent}); then the core's session puts back whoever does not stay ({@link GerRtzWhoStays}). Whatever
 * comes of it, Return to Zero is out afterwards; stamina and cooldown are taken only for a zero that happened.
 */
final class GerRtzZeroing {
    private static final Logger LOGGER = LogUtils.getLogger();

    private GerRtzZeroing() {}

    static void run(ServerLevel level, GerRtzMark mark, GerReturnToZeroAbility skill) {
        GerRtzHistory history = GerRtzHistory.of(level.getServer());
        if (history.marks.get(mark.owner()) != mark) {
            GerRtzRewindService.didNothing("it went out in the tick of the press");
            return;
        }
        try {
            ServerPlayer user = GerRtzRewindService.userOf(level, mark);
            if (user != null) {
                zero(history, level, user, mark, skill);
            }
        }
        catch (RuntimeException exception) {
            LOGGER.error("Return to Zero did not happen", exception);
            ServerPlayer user = mark.ownerIn(level);
            if (user != null) {
                GerRtzRewindService.failed(user, "it threw " + exception);
            }
        }
        finally {
            GerRtzRewindService.end(level.getServer(), mark);
        }
    }

    private static void zero(
            GerRtzHistory history,
            ServerLevel level,
            ServerPlayer presser,
            GerRtzMark mark,
            GerReturnToZeroAbility skill) {
        long point = mark.rewindPoint();
        TimeImmunities.Rewinder rewinder = GerRtzRewindService.rewinder(mark.owner());
        Set<UUID> erasing = GerRtzKingCrimson.captureActiveTimeEraseUsers(level);
        // The owner, R773: it takes a stop or an erase only of one within Requiem's four chunks, and it counts them
        // where they stand as the key is pressed, before the rewind moves anyone.
        ReachedTimes reached = GerRtzTimeStops.reachedTimes(
                level,
                GerReach.Point.of(GerReach.reference(presser)),
                erasing,
                timed -> timed != presser && TimeImmunities.exemptFromRewind(timed, point, rewinder));
        Set<UUID> held = whomTheShowHolds(level, presser, mark, point, rewinder);

        AABB region = mark.region(level);
        Set<UUID> players = new HashSet<>(mark.session().playersReached());
        players.remove(mark.owner());
        players.removeAll(GerRtzWhoStays.deadPlayers(mark, level.getServer()));
        // An open Dark Dimension cancels even for a friendly creature that crossed into it.
        boolean goesOn = ZeroingStartEvent.post(presser, level, region, point, players, mark.session().beingsAway());
        // the world may be another by now, and the user with it
        ServerPlayer owner = GerRtzRewindService.userOf(level, mark);
        if (owner == null) {
            GerRtzRewindService.didNothing("it went out while others took back what is theirs");
            return;
        }
        if (!goesOn) {
            GerRtzRewindService.didNothing("somebody or something here cannot be zeroed");
            GerRtzRewindService.end(level.getServer(), mark);
            ZeroingEvent.post(owner, level, region, false);
            return;
        }

        boolean dayTimeGoesBack = dayTimeGoesBack(level, owner, mark);
        GerRtzReturnForm sides = new GerRtzReturnForm(level, owner, mark);
        RewindTransaction rewind;
        try {
            rewind = mark.session().prepareRewind(RewindRequest.by(mark.owner())
                    .respectingTimeImmunities()
                    .leaving(sides.stays.toArray(UUID[]::new))
                    .leaving(mark.playerDrops.toArray(UUID[]::new))
                    .withoutWhatOthersGot()
                    .returningAs(sides));
        }
        catch (RuntimeException failure) {
            LOGGER.error("Could not prepare Return to Zero for {}", mark.owner(), failure);
            GerRtzRewindService.didNothing("the rewind could not be prepared");
            return;
        }
        if (!rewind.ready()) {
            GerRtzRewindService.failed(owner, "the core refuses it: " + rewind.refusal());
            return;
        }
        boolean[] done = new boolean[1];
        // what the rewind puts back itself is no hit for a Requiem to answer
        GerHitAnswerService.applyingOwnEffects(() -> done[0] = rewind.run());
        ServerPlayer user = mark.ownerIn(level);
        if (!done[0]) {
            GerRtzRewindService.failed(user, "the rewind failed and is " + rewind.status());
            return;
        }

        // Rule G1 (A2-EVENTS): the core ends the stops and the erase add-on
        // the erases that began after the mark inside its region (D6).
        Set<UUID> excluded = new HashSet<>(rewind.request().untouched());
        // The core records a Stand with its user, while the event also takes a Stand's own id.
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof StandEntity stand && stand.getUser() != null
                    && excluded.contains(stand.getUser().getUUID())) {
                excluded.add(stand.getUUID());
            }
        }
        excluded.addAll(reached.farErasers());
        afterwards(() -> {
            if (dayTimeGoesBack) {
                level.setDayTime(mark.dayTime());
            }
            pauseEnemies(level, user, mark);
            GerRtzTimeStops.terminatePostMarkTimeStops(history, level, mark, reached.stops());
            GerRtzTimeStops.terminateTimeStopsHolding(level, user, reached.stops());
        });
        afterwards(() -> GerHitAnswerService.applyingOwnEffects(() -> sides.restoreFriends(user, rewind.request())));
        afterwards(() -> RewindAppliedEvent.post(
                user,
                level,
                point,
                region,
                GerRtzRewindService.RETURN_TO_ZERO_SOURCE,
                excluded,
                reached.farStoppers()));
        StandPower power = StandPower.get(user);
        if (power != null) {
            power.consumeStamina(GerReturnToZeroAbility.STAMINA_COST);
            skill.setCooldownOnUse(power);
        }
        afterwards(() -> show(
                history, level, user, mark, held, GerRtzKingCrimson.anyTimeEraseEnded(level, erasing)));
        // whoever hears of a zero finds it over
        GerRtzRewindService.end(level.getServer(), mark);
        afterwards(() -> ZeroingEvent.post(user, level, region, false));
    }

    /** The zero has happened and stays so: one step that fails now is logged, and the others go on. */
    private static void afterwards(Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException exception) {
            LOGGER.error("Return to Zero happened, but not all that follows it", exception);
        }
    }

    // ---- the show, as long as what it undid

    /** Every living being in its chunks at the press but the user's own power and whoever is exempt. */
    private static Set<UUID> whomTheShowHolds(
            ServerLevel level, ServerPlayer user, GerRtzMark mark, long point, TimeImmunities.Rewinder rewinder) {
        Set<UUID> held = new HashSet<>();
        for (Entity entity : level.getAllEntities()) {
            // The owner, 2026-11-08: never the user's own power.
            if (entity instanceof LivingEntity
                    && entity != user
                    && !(entity instanceof StandEntity stand
                            && stand.getUser() == user)
                    && mark.contains(entity.blockPosition())
                    && !GerRtzWhoStays.keepsLandedVisual(entity.getType())
                    && !TimeImmunities.exemptFromRewind(entity, point, rewinder)) {
                held.add(entity.getUUID());
            }
        }
        return held;
    }

    private static void show(
            GerRtzHistory history,
            ServerLevel level,
            ServerPlayer user,
            GerRtzMark mark,
            Set<UUID> held,
            boolean timeEraseReturned) {
        // Rule G1 (T3-15): an erase the event left running began before the
        // mark and goes on, but the lockdown would end its held action.
        Set<UUID> erasingAfterRewind = GerRtzKingCrimson.captureActiveTimeEraseUsers(level);
        int elapsed = (int) Math.max(1L, level.getGameTime() - mark.tick());
        int keepTicks = Math.max(
                1,
                elapsed
                        - GerRtzRewindService.VFX_FADE_IN_TICKS
                        - GerRtzRewindService.VFX_FADE_OUT_TICKS);
        GerRtzPresentations.beginPresentation(
                history,
                level,
                user,
                GoldExperienceRequiemAddon.activeStand(user),
                mark,
                held,
                keepTicks,
                timeEraseReturned
                        ? GerRtzRewindService.VFX_MODE_TIME_ERASE
                        : GerRtzRewindService.VFX_MODE_NORMAL,
                erasingAfterRewind);
        if (elapsed > GerRtzRewindService.END_SOUND_MIN_DURATION_TICKS) {
            history.pendingEndSounds.put(
                    mark.owner(),
                    new PendingEndSound(
                            level.dimension(),
                            level.getGameTime()
                                    + GerRtzRewindService.END_SOUND_MIN_DURATION_TICKS,
                            Vec3.atCenterOf(mark.center()),
                            mark.owner()));
        }
    }

    private static void pauseEnemies(ServerLevel level, ServerPlayer user, GerRtzMark mark) {
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && mob.isAlive()
                    && mark.contains(mob.blockPosition()) && GerSides.isHostile(user, mob)) {
                GerCoreSeams.pauseAi(mob, GerRtzRewindService.ENEMY_AI_PAUSE_TICKS);
            }
        }
    }

    // ---- the day time

    /**
     * Rule G3: Made in Heaven's acceleration keeps the day time, unless the
     * one who accelerates stands inside the rewound area. Asked before the
     * rewind: it ends the acceleration of whoever goes back.
     */
    private static boolean dayTimeGoesBack(ServerLevel level, ServerPlayer user, GerRtzMark mark) {
        return LevelTimeRates.rate(
                        LevelTimeRates.Channel.TIME, level) <= 1.0F
                || acceleratingUserInside(level, user, mark);
    }

    /**
     * The core tells how fast a level's time runs, not who runs it. The one
     * who accelerates is ahead of everyone else in his own time, so he is
     * read off the core's per-entity rates: a player in the area whose own
     * time runs faster than the Requiem user's.
     */
    private static boolean acceleratingUserInside(ServerLevel level, ServerPlayer user, GerRtzMark mark) {
        float own = EntityTimeRates.rate(
                EntityTimeRates.Channel.BEING, user);
        for (ServerPlayer player : level.players()) {
            if (player != user
                    && player.isAlive()
                    && mark.contains(player.blockPosition())
                    && EntityTimeRates.rate(
                                    EntityTimeRates.Channel.BEING, player)
                            > own) {
                return true;
            }
        }
        return false;
    }
}
