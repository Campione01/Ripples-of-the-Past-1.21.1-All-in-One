package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistoryRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.ability.GerReturnToZeroMarkAbility;
import rotp.addons.ger.network.GerRtzPayloads.RunningPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * The marks of Return to Zero: setting one opens the core's session over the chunks round its user, the zero goes back to it
 * ({@link GerRtzZeroing}), and until then it goes out by itself as soon as {@link #userOf} finds nobody it could go on for.
 *
 * <p>The open session is the truth. What a player's state says of it, on both sides, is a mirror that each tick sets right,
 * so a rewind of that player's data or a new body for them cannot put it out or keep it lit.</p>
 */
public final class GerRtzRewindService {
    public static final int END_SOUND_MIN_DURATION_TICKS = 200;
    public static final int VFX_FADE_IN_TICKS = 8;
    public static final int VFX_FADE_OUT_TICKS = 15;
    public static final int VFX_EXPAND_TICKS = 4;
    public static final int VFX_CLOSE_TICKS = 0;
    public static final int VFX_MODE_NORMAL = 0;
    public static final int VFX_MODE_TIME_ERASE = 1;
    public static final int ENEMY_AI_PAUSE_TICKS = 10;
    /** From the start of a show: a press as early as that is the haste of the one before it. */
    public static final int SHOW_HASTE_TICKS = 20;
    public static final ResourceLocation RETURN_TO_ZERO_SOURCE =
            GoldExperienceRequiemAddon.id("return_to_zero");

    /** Why the last use did nothing; read by the game tests. */
    private static String lastRefusal = "";

    private GerRtzRewindService() {}

    // ---- the uses

    /**
     * Sets a mark where its user stands, in the place of an earlier one. It does nothing where zeroing is blocked and during
     * the show of their own zero, and says it if memory is full: then the earlier one stays.
     */
    public static void setMark(ServerLevel level, ServerPlayer owner) {
        setMark(level, owner, null);
    }

    /** Somebody stops time, see {@link #setMarks}. */
    public static void setMarksForTheStop(ServerLevel level, TimeStopState.Instance stop) {
        setMarks(level, GerRtzBeginning.of(level, stop));
    }

    /** Somebody erases time or steps through erased time, see {@link #setMarks}. */
    public static void setMarksForTheErase(TimeEraseStartEvent erase) {
        setMarks(erase.getLevel(), GerRtzBeginning.of(erase));
    }

    /** Somebody turns time back, see {@link #setMarks}. In a level that a rewind takes along but does not begin in nobody is near. */
    public static void setMarksForTheRewind(RewindStartEvent rewind) {
        if (rewind.getOrigin() != null) {
            setMarks(rewind.getLevel(), GerRtzBeginning.ofRewind(rewind.getOrigin()));
        }
    }

    /**
     * Every holder of Requiem near who has no mark gets one round themselves, their Stand out or not, for nothing and without
     * a word, as 1.2.3's TimeStopMixin does at a stop of time: whoever is caught in it can go back to before it. Nobody is
     * left out, neither whoever begins it nor anybody at a stop that Requiem cannot end.
     */
    private static void setMarks(ServerLevel level, GerRtzBeginning beginning) {
        if (GerRtzKingCrimson.isForetelling()) {
            return;
        }
        for (ServerPlayer holder : List.copyOf(level.players())) {
            if (holder.isAlive() && GoldExperienceRequiemAddon.isGerUser(holder) && beginning.isNear(holder)
                    && !isRunning(holder) && !hasActivePresentation(holder)) {
                setMark(level, holder, beginning);
            }
        }
    }

    /** @param beginning for what the mark comes by itself; null for one that its user sets */
    private static void setMark(ServerLevel level, ServerPlayer owner, @Nullable GerRtzBeginning beginning) {
        lastRefusal = "";
        MinecraftServer server = level.getServer();
        GerRtzHistory history = GerRtzHistory.of(server);
        if (GerZeroingRules.blocked(level) || owner.level() != level) {
            lastRefusal = "zeroing is unavailable in this level";
            return;
        }
        if (hasActivePresentation(owner)) {
            lastRefusal = "the show of their zero runs";
            return;
        }
        OpenResult<WholeWorldSession> opening = WorldHistory.openWholeWorld(server, WholeWorldRequest.of(
                RETURN_TO_ZERO_SOURCE,
                owner.getUUID(),
                new WholeWorldRequest.Square(
                        level.dimension(), owner.chunkPosition(), GerReturnToZeroAbility.CHUNK_RADIUS)).surviveRewinds());
        if (!opening.opened()) {
            if (beginning != null) {
                lastRefusal = "no automatic mark: " + opening.refusal();
            }
            else {
                refuseToBegin(owner, opening.refusal() == HistoryRefusal.BUDGET, "" + opening.refusal());
            }
            return;
        }
        GerRtzMark mark = new GerRtzMark(
                opening.session(),
                level,
                owner,
                GerReturnToZeroAbility.CHUNK_RADIUS,
                GerRtzTimeStops.captureTimeStopInstances(level, history, beginning != null ? beginning.stop() : null),
                beginning);
        GerRtzMark earlier = history.marks.put(owner.getUUID(), mark);
        if (earlier != null) {
            earlier.session().close();
        }
        setMirrorRight(owner, mark);
    }

    /**
     * The user holds the key of the mark while one stands. Letting go sets a new one; after
     * {@value GerReturnToZeroMarkAbility#WIPE_HOLD_TICKS} ticks it is wiped, and letting go does nothing any more. A hold that
     * is broken off does nothing either.
     *
     * @param maySet asked as the key goes up, whether the user may still set one
     * @return null if none stands
     */
    @Nullable
    public static HeldInput holdMark(ServerPlayer owner, BooleanSupplier maySet) {
        GerRtzMark mark = running(owner);
        if (mark == null) {
            return null;
        }
        mark.hold();
        return new MarkHold(mark, maySet);
    }

    private record MarkHold(GerRtzMark mark, BooleanSupplier maySet) implements HeldInput {
        @Override
        public void onKeyRelease(LivingEntity user) {
            if (mark.letGo() && user instanceof ServerPlayer owner && running(owner) == mark && maySet.getAsBoolean()) {
                setMark(owner.serverLevel(), owner);
            }
        }

        @Override
        public void onKeyReleaseBlocked(LivingEntity user) {
            mark.letGo();
        }

        @Override
        public void onKeyInterrupted(LivingEntity user) {
            mark.letGo();
        }
    }

    private static void refuseToBegin(ServerPlayer owner, boolean memoryFull, String why) {
        if (memoryFull) {
            lastRefusal = "there is no memory left: " + why;
            ConditionCheck.sendActionFailedMessage(null, ConditionCheck.createNegative("ger_rtz_history_budget"), owner);
        }
        else {
            failed(owner, "the core opened no session: " + why);
        }
    }

    /**
     * The zero: it happens at the end of this tick, if the mark still stands by then, in the level of the mark. Its user is in
     * another if somebody else's rewind has carried them there.
     */
    public static void zero(ServerPlayer owner, GerReturnToZeroAbility skill) {
        lastRefusal = "";
        GerRtzMark mark = running(owner);
        ServerLevel level = mark != null ? owner.server.getLevel(mark.dimension()) : null;
        if (level == null) {
            lastRefusal = "nothing runs";
        }
        else if (!WorldHistory.runAtSafePoint(owner.server, () -> GerRtzZeroing.run(level, mark, skill, false))) {
            lastRefusal = "the server is stopping";
        }
    }

    /** Whether one of theirs runs now. */
    public static boolean isRunning(ServerPlayer owner) {
        return running(owner) != null;
    }

    /** The mark that a death of this player can call now; null if there is none. They may be without health by then. */
    @Nullable
    static GerRtzMark standingMark(ServerPlayer owner) {
        GerRtzMark mark = running(owner);
        return mark != null && mark.opened() && mark.session().state() == HistorySession.State.OPEN
                && !GerZeroingRules.blocked(owner.level()) && mark.standsFor(owner)
                && GoldExperienceRequiemAddon.isGerUser(owner) ? mark : null;
    }

    /** Before a zero, D4C asks about a live creature with the whole corpse. What it has become can undo a friendly body too. */
    public static boolean returnsCreature(LivingEntity owner, LivingEntity creature) {
        if (GerSides.isHostile(owner, creature)) return true;
        GerRtzMark mark = owner instanceof ServerPlayer player ? running(player) : null;
        if (mark == null) return false;
        Map<UUID, WholeWorldSession.Being> beings = new HashMap<>();
        Set<UUID> stays = GerRtzWhoStays.of((ServerPlayer) owner, mark, beings);
        GerRtzWhoStays.takeOutRefilled(mark, beings, stays);
        return beings.containsKey(creature.getUUID()) && !stays.contains(creature.getUUID());
    }

    @Nullable
    private static GerRtzMark running(ServerPlayer owner) {
        GerRtzHistory history = GerRtzHistory.existing(owner.server);
        return history != null ? history.marks.get(owner.getUUID()) : null;
    }

    // ---- while it runs

    public static void tick(MinecraftServer server) {
        GerRtzHistory history = GerRtzHistory.of(server);
        for (GerRtzMark mark : List.copyOf(history.marks.values())) {
            ServerLevel level = server.getLevel(mark.dimension());
            ServerPlayer owner = level != null ? userOf(level, mark) : null;
            if (owner == null) {
                end(server, mark);
                continue;
            }
            if (TimeStopState.shouldFreezeOnServer(owner)) {
                mark.letGo();
            }
            else if (mark.heldFor(GerReturnToZeroMarkAbility.WIPE_HOLD_TICKS)) {
                end(server, mark);
                continue;
            }
            mark.lookForUser(owner);
            mark.follow(level, level.getGameTime());
            setMirrorRight(owner, mark);
        }
        keepWithinMemory(server, history);
        GerRtzPresentations.tick(server, history);
    }

    /**
     * The marks have no end of their own, and what the core notes for them grows by the hour: so together they keep to half
     * of what it allows all such sessions, and leave the rest to others (Bites the Dust). Over it the oldest goes, and only
     * with it goes the beginning of the core's list of what changed hands.
     */
    private static void keepWithinMemory(MinecraftServer server, GerRtzHistory history) {
        if (history.marks.isEmpty()) {
            return;
        }
        long most = HistorySettings.maxMemoryBytes() / 2L;
        for (GerRtzMark oldest : history.marks.values().stream()
                .sorted(Comparator.comparingLong(GerRtzMark::tick)).toList()) {
            if (heldBytes(server, history) <= most) {
                return;
            }
            ServerLevel level = server.getLevel(oldest.dimension());
            ServerPlayer owner = level != null ? oldest.ownerIn(level) : null;
            end(server, oldest);
            if (owner != null) {
                refuseToBegin(owner, true, "the marks hold more than " + most + " bytes");
            }
        }
    }

    /** What the marks hold, with the list of what changed hands unless somebody else has needed it for longer. */
    private static long heldBytes(MinecraftServer server, GerRtzHistory history) {
        long bytes = 0L;
        long oldest = Long.MAX_VALUE;
        for (GerRtzMark mark : history.marks.values()) {
            bytes += mark.session().usage().bytes();
            oldest = Math.min(oldest, mark.tick());
        }
        long since = oldest;
        boolean listIsOthers = WorldHistory.sessions(server).stream().anyMatch(session ->
                session instanceof WholeWorldSession && !session.source().equals(RETURN_TO_ZERO_SOURCE)
                        && session.markGameTime() >= 0L && session.markGameTime() < since);
        return listIsOthers ? bytes : bytes + HistoryRuntime.of(server).items.moves.bytes();
    }

    /**
     * For whom it goes on; null if it is over: its session is closed, or its user is gone, dead, without
     * their Requiem or has left its chunks ({@link GerRtzMark#standsFor}).
     */
    @Nullable
    static ServerPlayer userOf(ServerLevel level, GerRtzMark mark) {
        ServerPlayer owner = mark.ownerIn(level);
        // asked at every tick, also of one that is over: whether the core had taken its sample by then
        boolean opened = mark.opened();
        if (mark.session().state() == HistorySession.State.CLOSED) {
            HistoryCloseReason reason = mark.session().closeReason();
            // one that came by itself and never stood is not missed: its holder has pressed nothing
            if (owner != null && (opened ? reason == HistoryCloseReason.BUDGET : mark.beginning() == null)) {
                refuseToBegin(owner, reason == HistoryCloseReason.BUDGET, "" + reason);
            }
            return null;
        }
        return owner != null
                && owner.isAlive()
                && mark.standsFor(owner)
                && GoldExperienceRequiemAddon.isGerUser(owner)
                ? owner : null;
    }

    /** Puts it out: nothing of the world changes, and its session is gone. */
    static void end(MinecraftServer server, GerRtzMark mark) {
        GerRtzHistory history = GerRtzHistory.of(server);
        if (history.marks.remove(mark.owner(), mark)) {
            ServerPlayer owner = server.getPlayerList().getPlayer(mark.owner());
            ServerLevel level = server.getLevel(mark.dimension());
            if (owner == null && level != null) {
                owner = mark.ownerIn(level);
            }
            if (owner != null) {
                setMirrorRight(owner, null);
            }
        }
        mark.session().close();
    }

    private static void setMirrorRight(ServerPlayer owner, @Nullable GerRtzMark mark) {
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(owner);
        boolean changed = mark != null
                ? state.setReturnToZero(mark.tick(), mark.centerChunk(), mark.dimension())
                : state.setReturnToZero(0L, null, null);
        if (changed) {
            GerRtzPresentations.sendToPlayer(owner, RunningPayload.of(owner.getUUID(), state));
        }
    }

    /**
     * A Stand nullification over the box (R773, the Disabler) puts out those of this level whose chunks meet it, for every
     * user but the spared ones. They keep the ability.
     *
     * @return whose were put out
     */
    public static List<UUID> dropMarksMeeting(
            ServerLevel level, AABB box, Predicate<UUID> spared) {
        GerRtzHistory history = GerRtzHistory.existing(level.getServer());
        if (history == null) {
            return List.of();
        }
        List<UUID> ended = new ArrayList<>();
        for (GerRtzMark mark : List.copyOf(history.marks.values())) {
            if (mark.dimension().equals(level.dimension())
                    && !spared.test(mark.owner())
                    && mark.region(level).intersects(box)) {
                end(level.getServer(), mark);
                ended.add(mark.owner());
            }
        }
        return ended;
    }

    public static void playerLoggedOut(ServerPlayer player) {
        GerRtzMark mark = running(player);
        if (mark != null) {
            end(player.server, mark);
        }
        GoldExperienceRequiemAddon.playerState(player)
                .setReturnToZeroPresentationActive(false);
        // before they are saved
        GoldExperienceRequiemAddon.livingState(player)
                .clearReturnToZeroDisablesExcept(owner -> false, player);
    }

    public static void clear(MinecraftServer server) {
        GerRtzHistory.forget(server);
    }

    // ---- the zero

    /** Return to Zero of this user, as the rules of the core about who is exempt from it are told. */
    static TimeImmunities.Rewinder rewinder(UUID owner) {
        return new TimeImmunities.Rewinder(RETURN_TO_ZERO_SOURCE, owner);
    }

    static void failed(ServerPlayer owner, String why) {
        lastRefusal = why;
        owner.displayClientMessage(Component.translatable("geraddon.return_to_zero.commit_failed"), true);
    }

    static void didNothing(String why) {
        lastRefusal = why;
    }

    // ---- what is shown of it

    public static boolean hasActivePresentation(
            ServerPlayer owner) {
        return GerRtzHistory.of(owner.server)
                .presentations
                .containsKey(owner.getUUID());
    }

    /**
     * A press of the user during their show ends it. In the first {@value #SHOW_HASTE_TICKS} ticks it does nothing.
     *
     * @return whether their show runs: then the press is for nothing else
     */
    public static boolean pressDuringShow(ServerPlayer owner) {
        GerRtzPresentations.Presentation show = GerRtzHistory.of(owner.server).presentations.get(owner.getUUID());
        if (show == null || GerZeroingRules.blocked(owner.level())) {
            return false;
        }
        ServerLevel level = owner.server.getLevel(show.dimension());
        if (level == null || level.getGameTime() - show.startTick() >= SHOW_HASTE_TICKS) {
            forceClosePresentation(owner);
        }
        return true;
    }

    /**
     * Ends a show before its time: the end sound, which belongs to a show that ran out, falls with it. Tests of other modules
     * call it by this name.
     *
     * @return whether there was one
     */
    public static boolean forceClosePresentation(ServerPlayer owner) {
        GerRtzHistory history = GerRtzHistory.of(owner.server);
        if (!GerRtzPresentations.closePresentation(owner.server, history, owner.getUUID(), true)) {
            return false;
        }
        history.pendingEndSounds.remove(owner.getUUID());
        return true;
    }

    /** Shows a player who comes into a level, or gets a new body there, what runs in it. */
    public static void syncPlayer(ServerPlayer player) {
        if (GerZeroingRules.blocked(player.level())) {
            // Keep the original presentation in its level until return or expiry.
            GoldExperienceRequiemAddon.playerState(player).setReturnToZeroPresentationActive(false);
            if (player.hasData(GoldExperienceRequiemAddon.LIVING_STATE)) {
                GoldExperienceRequiemAddon.livingState(player).settleReturnToZeroDisable(player);
            }
            return;
        }
        GerRtzHistory history = GerRtzHistory.of(player.server);
        GerPlayerState state = GoldExperienceRequiemAddon.playerState(player);
        state.setReturnToZeroPresentationActive(history.presentations.containsKey(player.getUUID()));
        if (state.returnToZeroSetAt() > 0L) {
            // in another level their client begins with a new player, who knows of no mark
            GerRtzPresentations.sendToPlayer(player, RunningPayload.of(player.getUUID(), state));
        }
        GerRtzPresentations.sync(player, history);
    }

    // ---- other times

    /**
     * Owner Q3 (row T3-29): a summoned Requiem keeps Bites the Dust from
     * detonating on its user, whether Return to Zero runs or not.
     */
    public static boolean returnsDetonationToZero(Entity target) {
        return target instanceof LivingEntity user
                && user.isAlive()
                && !GerZeroingRules.blocked(user.level())
                && GoldExperienceRequiemAddon.activeStand(user) != null;
    }

    public static void timeStopAdded(
            ServerLevel level,
            TimeStopState.Instance instance) {
        GerRtzTimeStops.timeStopAdded(level, instance);
    }

    public static void timeStopRemoved(
            ServerLevel level,
            TimeStopState.Instance instance) {
        GerRtzTimeStops.timeStopRemoved(level, instance);
    }

    // Read by the game tests.
    /** Why the last use did nothing, for a test's message; empty after one that did. Server thread. */
    public static String lastRefusalForTests() {
        return lastRefusal;
    }

    public static boolean hasHistoryForTests(MinecraftServer server) {
        return GerRtzHistory.existing(server) != null;
    }
}
