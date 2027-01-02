package rotp.addons.twoh.overwrite.rewind;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohProjectileStasis;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionRewind;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.TurnedBlocks;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;

/**
 * No rewind takes a completed overwrite back, but a rewind of the whole world takes back the files that tell of it.
 * They are put in line here with the beings and blocks it left alone, so that nobody is lost, doubled or without a body.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class OverwriteRewind {
    private static final Map<MinecraftServer, Pending> REWINDS = new WeakHashMap<>();
    /** What a Return to Zero calls itself. */
    private static final ResourceLocation RETURN_TO_ZERO = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
    private static final ResourceLocation MANDOM = ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind");
    /** Whether a write that takes back one place is planned or made just now. Server thread. */
    private static boolean isOnOnePlace;
    /** Of the Return to Zero in this tick; null if there is none, or nothing was written since its moment. Server thread. */
    @Nullable
    private static ZeroedWrites zeroed;

    private record Pending(UUID session, List<Consumer<Left>> records) {}

    private OverwriteRewind() {}

    /** What a rewind of the whole world did not take back. */
    public record Left(MinecraftServer server, RewindRequest request, WholeWorldSession session) {
        /** A being that was erased, changed or brought back since the mark, or a write that was undone since. */
        public boolean touched(UUID id) {
            return request.respectsTimeImmunities() && TwohRewindJournal.touchedSince(server, id, session.markGameTime());
        }

        public boolean being(UUID id) {
            return request.untouched().contains(id) || touched(id);
        }

        /** The body somebody has now, if it is loaded in any world. */
        @Nullable
        public Entity body(UUID id) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity body = level.getEntity(id);
                if (body != null) return body;
            }
            return null;
        }

        public boolean block(ServerLevel level, BlockPos pos) {
            return !session.reaches(level.dimension(), new ChunkPos(pos)) || request.respectsTimeImmunities()
                    && TimeImmunities.exemptFromRewind(level, pos, session.markGameTime(),
                            new TimeImmunities.Rewinder(session.source(), request.rewinder()));
        }
    }

    /**
     * Plans or makes a write that takes back one place. Like a rewind of the whole world it is made at the safe point, but our
     * records do not go back with it.
     */
    public static <T> T onOnePlace(Supplier<T> work) {
        boolean before = isOnOnePlace;
        isOnOnePlace = true;
        try {
            return work.get();
        } finally {
            isOnOnePlace = before;
        }
    }

    /** A place that goes back gives a cell another block than the write or undo that the journal knows of. */
    public static void beforeSilentWrite(ServerLevel level, BlockPos pos) {
        if (!isOnOnePlace) return;
        TwohRewindJournal.readAgain(level, pos);
        TurnedBlocks.forget(level, pos);
    }

    /** Whether a rewind of the whole world is being made just now, or told of. */
    public static boolean isOfWholeWorld(MinecraftServer server) {
        return REWINDS.containsKey(server);
    }

    /**
     * Whether the rewind that asks is one of the whole world, which takes our records back too. Those are staged at the safe
     * point only, but so are a write on one place, Mandom and a Return to Zero, which leave them as they are.
     */
    public static boolean takesRecordsBack(MinecraftServer server, Rewinder rewinder) {
        return WorldHistory.atSafePoint(server) && !isOnOnePlace && !rewinder.source().equals(RETURN_TO_ZERO)
                && !rewinder.source().equals(MANDOM);
    }

    /**
     * Whether this rewinder may take back what somebody wrote with The World Over Heaven: only a Return to Zero does, and only
     * if its user has more parts of the Saint's Corpse. A writer who is not known is left alone.
     */
    public static boolean mayZero(Rewinder rewinder, @Nullable UUID writer) {
        return rewinder.source().equals(RETURN_TO_ZERO) && rewinder.user() != null && writer != null && ZeroingContest.of(
                ServerLifecycleHooks.getCurrentServer(), writer, rewinder.user()) == ZeroingContest.Standing.LESS;
    }

    /** The journal's answer for a body or a thing; see {@link TwohRewindJournal#exemptsEntity}. */
    public static boolean holdsEntity(ServerLevel level, UUID id, long rewindPoint, Rewinder rewinder) {
        return TwohRewindJournal.holdsEntity(level, id, rewindPoint, zeroedBy(rewinder, rewindPoint));
    }

    /** The journal's answer for a block; see {@link TwohRewindJournal#exemptsBlock}. */
    public static boolean holdsBlock(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
        return TwohRewindJournal.holdsBlock(level, pos, rewindPoint, zeroedBy(rewinder, rewindPoint));
    }

    @Nullable
    private static ZeroedWrites zeroedBy(Rewinder rewinder, long rewindPoint) {
        return zeroed != null && zeroed.answers(rewinder, rewindPoint) ? zeroed : null;
    }

    /** Answers every rewind, those that Gold Experience Requiem and Mandom do by themselves included. */
    public static boolean leavesEntity(ServerLevel level, UUID id, long rewindPoint, Rewinder rewinder) {
        MinecraftServer server = level.getServer();
        // A rewind of the whole world may bring a used-up thing back with what others had put into it at the mark, because that
        // is laid down again afterwards.
        return TwohRewindJournal.holdsTouched(level, id, rewindPoint, zeroedBy(rewinder, rewindPoint))
                || !takesRecordsBack(server, rewinder) && TwohRewindJournal.formerSince(server, id, rewindPoint)
                || isOnOnePlace && TwohRewindJournal.filledFormerSince(server, id, rewindPoint)
                || ConversionRewind.leaves(level, id, rewindPoint, rewinder);
    }

    public static boolean leavesBlock(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
        // What lay in a used-up block lies beside it now. Only a write on one place keeps that there, for the others the block
        // has to come back with it.
        return ConversionRewind.leaves(level, pos, rewindPoint, rewinder)
                || isOnOnePlace && TwohRewindJournal.formerBlockSince(level, pos, rewindPoint);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeWrite(RealityOverwriteEvent.Pre event) {
        TwohRewindJournal.beginWrite(event.user().server);
    }

    /** An undo is no write, and only the add-on that has written something else knows what is left of it. */
    @SubscribeEvent
    public static void afterWrite(RealityOverwriteEvent.Post event) {
        var target = event.target();
        var operation = OverwriteDefinitions.current().operation(event.operation());
        if (operation == null || operation.handler() == Handler.RESTORE_TRUTH || operation.handler() == Handler.EXTERNAL
                || target == null || !(target.level() instanceof ServerLevel level)) return;
        boolean lasts = !(target instanceof Player) && OverwriteStates.records(target).stream()
                .anyMatch(state -> state.createdGameTime() == level.getGameTime());
        TwohRewindJournal.nameWriter(level, target, event.user().getUUID(), lasts);
    }

    /**
     * A zombie that drowns, or a tadpole that is written into a frog: first of all, before anything that comes of it is noted.
     * Of a mod's creature nobody else may tell.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTurned(CreatureTurnedEvent event) {
        turned(event.getFrom(), event.getInto());
    }

    /** By now the old body may have left its level, and what was noted of it then belongs to the new one too. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTurned(LivingConversionEvent.Post event) {
        turned(event.getEntity(), event.getOutcome());
    }

    private static void turned(LivingEntity former, LivingEntity body) {
        if (former instanceof Player || !(former.level() instanceof ServerLevel level)) return;
        TwohRewindJournal.turned(level, former.getUUID(), body.getUUID());
    }

    /**
     * The writes that a Return to Zero may take back are undone at the normal priority, between this and {@link #afterUndo}.
     * Whoever cancels it does so before this, or an undo would stay open.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void beforeUndo(ZeroingStartEvent event) {
        MinecraftServer server = event.getLevel().getServer();
        forgetZeroed(server);
        if (!TwohRewindJournal.beginUndo(server, event.getRewindPoint())) return;
        try {
            zeroed = new ZeroedWrites(server, new Rewinder(RETURN_TO_ZERO, event.getUser().getUUID()), event.getRewindPoint(),
                    event.getPlayers());
        } catch (RuntimeException failure) {
            // The undos are still to come and must be done. All that was written on is then left alone, as by any other rewind.
            forgetZeroed(server);
            LogUtils.getLogger().error("[TWOH-OVERWRITE] The writes before a Return to Zero could not be listed", failure);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterUndo(ZeroingStartEvent event) {
        if (zeroed == null) return;
        try {
            zeroed.settle(TwohRewindJournal.endUndo(event.getLevel().getServer()));
        } catch (RuntimeException failure) {
            forgetZeroed(event.getLevel().getServer());
            LogUtils.getLogger().error("[TWOH-OVERWRITE] The writes left by a Return to Zero could not be listed", failure);
        }
    }

    private static void forgetZeroed(MinecraftServer server) {
        zeroed = null;
        TwohRewindJournal.endUndo(server);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeRewind(WorldRewindEvent.Pre event) {
        MinecraftServer server = event.getServer();
        REWINDS.put(server, new Pending(event.getSession().id(), List.of(
                // Freeing a player changes his mode, which would end his erasure: the forms come first.
                ConversionRewind.beforeRewind(server),
                DisplacedPlayers.beforeRewind(server),
                OverwriteStates.beforeRewind(server),
                StandOverwrites.beforeRewind(server),
                TwohProjectileStasis.beforeRewind(server),
                BlockOverwrites.beforeRewind(server),
                CellLedger.beforeRewind(server),
                ReviveRecords.beforeRewind(server))));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void afterRewind(WorldRewindEvent.Post event) {
        MinecraftServer server = event.getServer();
        Pending pending = REWINDS.remove(server);
        if (pending == null || !pending.session().equals(event.getSession().id())) return;
        var left = new Left(server, event.getRequest(), event.getSession());
        for (Consumer<Left> record : pending.records()) {
            try {
                record.accept(left);
            } catch (RuntimeException failure) {
                LogUtils.getLogger().error("[TWOH-OVERWRITE] A record could not be put in line with the rewound world", failure);
            }
        }
        server.getPlayerList().getPlayers().forEach(DisplacedPlayers::refreshRows);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        REWINDS.clear();
        zeroed = null;
    }

    @SubscribeEvent
    public static void endTick(ServerTickEvent.Post event) {
        // Both events of a rewind come within one safe point. A failed rewind sends no second one.
        REWINDS.remove(event.getServer());
        if (zeroed != null) forgetZeroed(event.getServer());
        TwohRewindJournal.endTick(event.getServer());
        WrittenAgain.endTick(event.getServer());
    }
}
