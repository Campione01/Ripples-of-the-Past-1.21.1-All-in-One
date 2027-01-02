package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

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
import rotp.core.subsystems.timestop.TimeStopState;
import com.mojang.logging.LogUtils;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.state.GerRtzPresentations.PendingEndSound;
import rotp.addons.ger.state.GerRtzTimeStops.ReachedTimes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The zero, in one go at the end of the tick of its press. Others are asked first and take back what they keep records of
 * ({@link ZeroingStartEvent}); then the core's session puts back whoever does not stay ({@link GerRtzWhoStays}). Its user stays
 * where they are, unless somebody else's rewind has carried them out of the square or their death has called the zero
 * ({@link GerRtzDeathZero}): then they stand where they stood at the mark. A zero that happened uses up its mark and takes stamina and cooldown; one that did not takes nothing, moves nobody and
 * leaves the mark.
 */
final class GerRtzZeroing {
    private static final Logger LOGGER = LogUtils.getLogger();

    private GerRtzZeroing() {}

    /** @param atDeath whether it is their death that calls it: then they too go back to where they stood at the mark */
    static void run(ServerLevel level, GerRtzMark mark, GerReturnToZeroAbility skill, boolean atDeath) {
        GerRtzHistory history = GerRtzHistory.of(level.getServer());
        if (history.marks.get(mark.owner()) != mark) {
            GerRtzRewindService.didNothing("it went out in the tick of the press");
            return;
        }
        Whereabouts outside = null;
        try {
            ServerPlayer user = GerRtzRewindService.userOf(level, mark);
            if (user != null) {
                // The owner, R773: it takes a stop or an erase only of one within Requiem's four chunks, and it counts them
                // where they stand as the key is pressed, before anything moves anyone.
                GerReach.Point reach = GerReach.Point.of(GerReach.reference(user));
                boolean isThere = true;
                boolean goesBack = atDeath || mark.isUserCarriedOut();
                if (goesBack) {
                    // before the others are asked, for some of them answer only a user who is in the level
                    outside = Whereabouts.of(user);
                    isThere = put(user, level, mark.userPlace());
                }
                if (isThere) {
                    zero(history, level, user, reach, mark, skill, goesBack);
                }
                else {
                    GerRtzRewindService.failed(user, "they could not come back into the level of the mark");
                }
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
            if (mark.isUsedUp()) {
                GerRtzRewindService.end(level.getServer(), mark);
            }
            else if (outside != null) {
                outside.putBack(mark.ownerIn(level));
            }
        }
    }

    /** Where a user whom somebody else's rewind has carried out was as they pressed: a zero that does not happen moves nobody. */
    private record Whereabouts(ServerLevel level, GhostPose pose, float fallDistance, @Nullable Entity mount) {
        static Whereabouts of(ServerPlayer user) {
            return new Whereabouts(user.serverLevel(), GhostPose.of(user), user.fallDistance, user.getVehicle());
        }

        void putBack(@Nullable ServerPlayer user) {
            if (user == null) {
                return;
            }
            put(user, level, pose);
            user.fallDistance = fallDistance;
            if (mount != null && mount.isAlive()) {
                user.startRiding(mount, true);
            }
        }
    }

    /** @return whether they are in that level now */
    private static boolean put(ServerPlayer user, ServerLevel level, GhostPose place) {
        user.teleportTo(level, place.position().x, place.position().y, place.position().z, Set.of(),
                place.yRot(), place.xRot());
        user.setDeltaMovement(Vec3.ZERO);
        user.resetFallDistance();
        // a stop of time that holds them would pull them back to where it has pinned them
        TimeStopState.repinOrReleaseOnServer(user);
        return user.level() == level;
    }

    /** @param reach where Requiem was as the key was pressed */
    private static void zero(
            GerRtzHistory history,
            ServerLevel level,
            ServerPlayer presser,
            GerReach.Point reach,
            GerRtzMark mark,
            GerReturnToZeroAbility skill,
            boolean userGoesBack) {
        long point = mark.rewindPoint();
        TimeImmunities.Rewinder rewinder = GerRtzRewindService.rewinder(mark.owner());
        Set<UUID> erasing = GerRtzKingCrimson.captureActiveTimeEraseUsers(level);
        ReachedTimes reached = GerRtzTimeStops.reachedTimes(
                level,
                reach,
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
            ZeroingEvent.post(owner, level, region, false);
            return;
        }

        boolean dayTimeGoesBack = dayTimeGoesBack(level, owner, mark);
        GerRtzReturnForm sides = new GerRtzReturnForm(owner, mark);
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
        Map<UUID, List<GhostPose>> ways = mark.waysBack(level, owner);
        boolean[] done = new boolean[1];
        // what the rewind puts back itself is no hit for a Requiem to answer
        GerHitAnswerService.applyingOwnEffects(() -> done[0] = rewind.run());
        ServerPlayer user = mark.ownerIn(level);
        if (!done[0]) {
            GerRtzRewindService.failed(user, "the rewind failed and is " + rewind.status());
            return;
        }
        mark.useUp();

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
        if (userGoesBack) {
            // another Requiem's show may still lead them: as it ends it puts them at its own goal
            afterwards(() -> {
                GoldExperienceRequiemAddon.livingState(user).clearReturnToZeroDisablesExcept(another -> false, user);
                if (!user.position().equals(mark.userPlace().position())) {
                    put(user, level, mark.userPlace());
                }
            });
        }
        afterwards(() -> RewindAppliedEvent.post(
                user,
                level,
                point,
                region,
                GerRtzRewindService.RETURN_TO_ZERO_SOURCE,
                excluded,
                reached.farStoppers()));
        GerRtzBeginning.Eraser eraser = mark.beginning() != null ? mark.beginning().eraser() : null;
        if (eraser != null) {
            // Their erase began in the tick of the mark, which for King Crimson is not after it: it is asked for the tick before.
            afterwards(() -> GerRtzKingCrimson.endErasesBegunAfter(new RewindAppliedEvent(
                    user, level, point - 1L, region, GerRtzRewindService.RETURN_TO_ZERO_SOURCE, excluded,
                    reached.farStoppers())));
            afterwards(() -> putWhereTheyStoodBefore(level, mark, eraser, rewind.request().untouched()));
        }
        StandPower power = StandPower.get(user);
        if (power != null) {
            power.consumeStamina(GerReturnToZeroAbility.STAMINA_COST);
            skill.setCooldownOnUse(power);
        }
        afterwards(() -> show(
                history, level, user, mark, held, ways, GerRtzKingCrimson.anyTimeEraseEnded(level, erasing)));
        // whoever hears of a zero finds it over
        GerRtzRewindService.end(level.getServer(), mark);
        afterwards(() -> ZeroingEvent.post(user, level, region, false));
    }

    /** The core's sample is of the end of the tick, when a step through erased time was over already. */
    private static void putWhereTheyStoodBefore(
            ServerLevel level, GerRtzMark mark, GerRtzBeginning.Eraser eraser, Set<UUID> untouched) {
        Vec3 stood = eraser.stood();
        if (!untouched.contains(eraser.id()) && mark.contains(BlockPos.containing(stood))
                && level.getEntity(eraser.id()) instanceof LivingEntity body && body.isAlive() && !body.isPassenger()
                && !body.position().equals(stood)) {
            body.teleportTo(stood.x, stood.y, stood.z);
        }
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

    // ---- the show, as long as the way back

    /**
     * The user's opponents in its chunks at the press but whoever is exempt. Friends and creatures that are no enemies stay
     * free (R778).
     */
    private static Set<UUID> whomTheShowHolds(
            ServerLevel level, ServerPlayer user, GerRtzMark mark, long point, TimeImmunities.Rewinder rewinder) {
        Set<UUID> held = new HashSet<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living
                    && GerSides.isOpponent(user, living)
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
            Map<UUID, List<GhostPose>> ways,
            boolean timeEraseReturned) {
        // Rule G1 (T3-15): an erase the event left running began before the
        // mark and goes on, but the lockdown would end its held action.
        Set<UUID> erasingAfterRewind = GerRtzKingCrimson.captureActiveTimeEraseUsers(level);
        int elapsed = (int) Math.max(1L, level.getGameTime() - mark.tick());
        int walkTicks = Math.min(elapsed, GerRtzPath.WHOLE_WAY_TICKS);
        int keepTicks = Math.max(
                1,
                walkTicks
                        - GerRtzRewindService.VFX_EXPAND_TICKS
                        - GerRtzRewindService.VFX_FADE_OUT_TICKS);
        GerRtzPresentations.beginPresentation(
                history,
                level,
                user,
                GoldExperienceRequiemAddon.activeStand(user),
                mark,
                held,
                ways,
                walkTicks,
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
