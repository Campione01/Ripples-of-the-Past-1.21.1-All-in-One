package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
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
 * Return to Zero as it runs: the first use opens the core's session over the chunks round its user, the second one zeroes
 * ({@link GerRtzZeroing}), and until then it goes out by itself as soon as {@link #userOf} finds nobody it could go on for.
 *
 * <p>The open session is the truth. What a player's state says of it, on both sides, is a mirror that each tick sets right,
 * so a rewind of that player's data or a new body for them cannot put it out or keep it lit.</p>
 */
public final class GerRtzRewindService {
    public static final int ENTITY_SAMPLE_INTERVAL_TICKS = 10;
    public static final int MAX_ENTITY_FRAMES = 1_200;
    public static final int MAX_GHOST_POINTS_PER_ENTITY = 120;
    public static final double MIN_GHOST_DISTANCE = 0.75D;
    public static final int END_SOUND_MIN_DURATION_TICKS = 200;
    public static final int VFX_FADE_IN_TICKS = 8;
    public static final int VFX_FADE_OUT_TICKS = 15;
    public static final int VFX_EXPAND_TICKS = 4;
    public static final int VFX_CLOSE_TICKS = 0;
    public static final int VFX_MODE_NORMAL = 0;
    public static final int VFX_MODE_TIME_ERASE = 1;
    public static final int ENEMY_AI_PAUSE_TICKS = 10;
    public static final ResourceLocation RETURN_TO_ZERO_SOURCE =
            GoldExperienceRequiemAddon.id("return_to_zero");

    /** Two quick presses are one: the second would zero what the first has only just begun. */
    private static final int REPEAT_GUARD_TICKS = 10;
    private static final int CANCEL_HOLD_TICKS = 20;

    /** Why the last use did nothing; read by the game tests. */
    private static String lastRefusal = "";

    private GerRtzRewindService() {}

    // ---- the uses

    /** The first use. It does nothing where zeroing is blocked and where it runs already, and says it if memory is full. */
    public static void begin(ServerLevel level, ServerPlayer owner) {
        lastRefusal = "";
        MinecraftServer server = level.getServer();
        GerRtzHistory history = GerRtzHistory.of(server);
        if (GerZeroingRules.blocked(level) || owner.level() != level) {
            lastRefusal = "zeroing is unavailable in this level";
            return;
        }
        if (history.marks.containsKey(owner.getUUID())) {
            lastRefusal = "it runs already";
            return;
        }
        OpenResult<WholeWorldSession> opening = WorldHistory.openWholeWorld(server, WholeWorldRequest.of(
                RETURN_TO_ZERO_SOURCE,
                owner.getUUID(),
                new WholeWorldRequest.Square(
                        level.dimension(), owner.chunkPosition(), GerReturnToZeroAbility.CHUNK_RADIUS)));
        if (!opening.opened()) {
            refuseToBegin(owner, opening.refusal() == HistoryRefusal.BUDGET, "" + opening.refusal());
            return;
        }
        history.marks.put(owner.getUUID(), new GerRtzMark(
                opening.session(),
                level,
                owner,
                GerReturnToZeroAbility.CHUNK_RADIUS,
                GerReturnToZeroAbility.DURATION_TICKS,
                GerRtzTimeStops.captureTimeStopInstances(level, history)));
        setMirrorRight(owner, history.marks.get(owner.getUUID()));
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

    /** The second use: the zero happens at the end of this tick, if it still runs by then. */
    public static void zero(ServerLevel level, ServerPlayer owner, GerReturnToZeroAbility skill) {
        lastRefusal = "";
        GerRtzMark mark = running(owner);
        if (mark == null) {
            lastRefusal = "nothing runs";
        }
        else if (!WorldHistory.runAtSafePoint(level.getServer(), () -> GerRtzZeroing.run(level, mark, skill))) {
            lastRefusal = "the server is stopping";
        }
    }

    /** Whether one of theirs runs now. */
    public static boolean isRunning(ServerPlayer owner) {
        return running(owner) != null;
    }

    /** Before a zero, D4C asks about a live creature with the whole corpse. A conversion can undo a friendly body too. */
    public static boolean returnsCreature(LivingEntity owner, LivingEntity creature) {
        if (GerSides.isHostile(owner, creature)) return true;
        var mark = owner instanceof ServerPlayer player ? running(player) : null;
        var conversion = mark == null ? null : mark.conversions().get(creature.getUUID());
        return conversion != null && !conversion.wasHostile() && mark.session().beings().stream()
                .anyMatch(being -> being.id().equals(conversion.first()) && being.then() != null);
    }

    /** Whether it was lit so short a time ago that a press now belongs to the one that lit it. */
    public static boolean justBegun(ServerPlayer owner) {
        GerRtzMark mark = running(owner);
        return mark != null && owner.level().getGameTime() - mark.tick() < REPEAT_GUARD_TICKS;
    }

    /** The user holds the key that puts it out without a trace: after {@value #CANCEL_HOLD_TICKS} ticks it is out. */
    public static void holdToCancel(ServerPlayer owner) {
        GerRtzMark mark = running(owner);
        if (mark != null) {
            mark.holdToCancel();
        }
    }

    /** @return whether that key was held until now, and it still runs */
    public static boolean letGoOfCancel(ServerPlayer owner) {
        GerRtzMark mark = running(owner);
        return mark != null && mark.letGo();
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
            if (owner == null || mark.heldFor(CANCEL_HOLD_TICKS)) {
                end(server, mark);
                continue;
            }
            long now = level.getGameTime();
            if (now % ENTITY_SAMPLE_INTERVAL_TICKS == 0L) {
                mark.capturePoseFrame(level, now);
            }
            setMirrorRight(owner, mark);
        }
        GerRtzPresentations.tick(server, history);
    }

    /**
     * For whom it goes on; null if it is over: its session is closed, its time is up, or its user is gone, dead, without
     * their Requiem or no longer in its chunks.
     */
    @Nullable
    static ServerPlayer userOf(ServerLevel level, GerRtzMark mark) {
        ServerPlayer owner = mark.ownerIn(level);
        // asked at every tick, also of one that is over: whether the core had taken its sample by then
        boolean opened = mark.opened();
        if (mark.session().state() == HistorySession.State.CLOSED) {
            if (!opened && owner != null) {
                HistoryCloseReason reason = mark.session().closeReason();
                refuseToBegin(owner, reason == HistoryCloseReason.BUDGET, "" + reason);
            }
            return null;
        }
        return owner != null
                && owner.level() == level
                && owner.isAlive()
                && level.getGameTime() < mark.endsAt()
                && mark.contains(owner.blockPosition())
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
                ? state.setReturnToZero(mark.endsAt(), mark.centerChunk(), mark.dimension())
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

    public static boolean forceClosePresentation(ServerPlayer owner) {
        return !GerZeroingRules.blocked(owner.level())
                && GerRtzPresentations.closePresentation(
                        owner.server, GerRtzHistory.of(owner.server), owner.getUUID(), true);
    }

    /** Shows a player who comes into a level, or gets a new body there, what runs in it. */
    public static void syncPlayer(ServerPlayer player) {
        if (GerZeroingRules.blocked(player.level())) {
            // Keep the original presentation in its level until return or expiry.
            GoldExperienceRequiemAddon.playerState(player).setReturnToZeroPresentationActive(false);
            if (player.hasData(GoldExperienceRequiemAddon.LIVING_STATE)) {
                GoldExperienceRequiemAddon.livingState(player).clearReturnToZeroDisablesExcept(owner -> false);
            }
            return;
        }
        GerRtzHistory history = GerRtzHistory.of(player.server);
        GoldExperienceRequiemAddon.playerState(player)
                .setReturnToZeroPresentationActive(
                        history.presentations.containsKey(
                                player.getUUID()));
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
