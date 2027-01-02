package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import rotp.addons.mandom.state.MandomRewindPlan.Mutation;
import rotp.addons.mandom.state.MandomRewindPlan.Operation;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.subsystems.history.HistoryRuntime;

/** Carries a settled rewind out whole, or takes back all of it. */
final class MandomRewindCommit {
    private static final Logger LOGGER = LogUtils.getLogger();
    // the game's own limit for shapes that change one another
    private static final int SHAPE_DEPTH = 512;

    private record Laid(Vec3 at, List<ItemStack> stacks) {}

    private final ServerLevel level;
    private final MandomLevelHistory history;
    private final MandomRewindPlan plan;
    private final LivingEntity user;
    @Nullable private final LivingEntity performer;
    /** Whoever this rewind made. */
    private final List<Entity> made = new ArrayList<>();
    // Given out only once nothing takes the rewind back: what lies on the ground would then be there twice.
    private final Map<ServerPlayer, List<ItemStack>> displaced = new LinkedHashMap<>();
    private final List<Laid> laid = new ArrayList<>();
    private List<Runnable> transfers = List.of();

    MandomRewindCommit(ServerLevel level, MandomLevelHistory history, MandomRewindPlan plan, LivingEntity user,
            @Nullable LivingEntity performer) {
        this.level = level;
        this.history = history;
        this.plan = plan;
        this.user = user;
        this.performer = performer;
    }

    /** @return false if a step failed: then everything is as it was, and the log says what was not */
    boolean run(boolean restoreDayTime, long tick) {
        long dayTime = level.getDayTime();
        AtomicRollbackJournal.Entry blocks = plan.blocks().asJournalEntry("mandom_rewind_blocks");
        MandomRewindService.enterApply();
        try {
            List<BlockCopy> replaced = new ArrayList<>();
            for (BlockPos pos : plan.places()) {
                BlockCopy before = history.blocks.before(level, pos, tick);
                if (before != null) {
                    replaced.add(before);
                }
            }
            // Before anybody gets their place: what a player began since may move others as it ends.
            for (Mutation mutation : plan.entities()) {
                if (mutation.operation() == Operation.RESTORE && mutation.live() instanceof ServerPlayer player
                        && mutation.target().copy() == null) {
                    MandomEntityRestore.endLaterEffects(level, player, mutation.target());
                }
            }
            // Getting off moves a rider, and a seat that moves takes them along: so before anybody gets their place.
            for (Mutation mutation : plan.entities()) {
                if (mutation.live() != null) {
                    mutation.live().stopRiding();
                }
            }
            blocks.apply().run();
            plan.entities().forEach(this::apply);
            for (Mutation mutation : plan.entities()) {
                if (mutation.target() != null) {
                    MandomEntityRestore.restoreRelationships(level, mutation.target());
                }
            }
            if (restoreDayTime) {
                level.setDayTime(plan.dayTime());
            }
            plan.entities().forEach(this::sync);
            // The cast is a change on every other user's timeline.
            var inverse = history.transfers.inverse(plan.targetTick(), plan.retained());
            transfers = MandomReturnedItems.stage(level, plan, replaced, inverse);
            history.committed(level, plan, replaced, tick, inverse);
            return true;
        }
        catch (RuntimeException exception) {
            LOGGER.error("Mandom rewind commit failed; applying inverse journal", exception);
            if (!rollback(blocks, dayTime)) {
                LOGGER.error("Mandom rewind inverse journal was not fully restored");
            }
            return false;
        }
        finally {
            MandomRewindService.exitApply();
        }
    }

    private void apply(Mutation mutation) {
        Entity live = mutation.live();
        MandomEntitySnapshot target = mutation.target();
        switch (mutation.operation()) {
            case RESTORE -> {
                if (live instanceof LivingEntity being) {
                    StandUniquenessApi.comesBack(being);
                }
                List<ItemStack> over = target.copy() != null
                        ? MandomEntityRestore.putBack(level, live, mutation.present(), target, isPerforming(live))
                        : MandomEntityRestore.applyEntitySnapshot(level, live, target);
                if (live instanceof ServerPlayer player) {
                    displaced.put(player, over);
                }
                else {
                    laid.add(new Laid(target.position(), over));
                }
            }
            // what it holds goes back with the rewind, so nothing may fall, as from a chest boat or a Stand's hands
            case REMOVE -> laid.add(new Laid(live.position(), WorldCopies.takeOut(live)));
            case RECREATE -> {
                List<ItemStack> over = new ArrayList<>();
                made.add(MandomEntityRestore.recreate(level, target, ProofItems.STAY, over));
                laid.add(new Laid(target.position(), over));
            }
        }
    }

    private boolean isPerforming(Entity entity) {
        return entity == user || entity == performer;
    }

    private void sync(Mutation mutation) {
        Entity entity = level.getEntity(mutation.uuid());
        if (entity != null) {
            MandomEntityRestore.syncEntity(level, entity);
        }
    }

    // ---- back again

    private boolean rollback(AtomicRollbackJournal.Entry blocks, long dayTime) {
        boolean complete = true;
        for (Mutation mutation : plan.entities()) {
            if (mutation.operation() == Operation.RECREATE) {
                complete &= takeBack("remove recreated entity " + mutation.uuid(), () -> made.stream()
                        .filter(entity -> entity.getUUID().equals(mutation.uuid())).forEach(WorldCopies::takeOut));
            }
            else {
                complete &= takeBack("restore entity " + mutation.uuid(), () -> undo(mutation.live(), mutation.present()));
            }
        }
        for (Mutation mutation : plan.entities()) {
            if (mutation.present() != null) {
                complete &= takeBack("restore the relationships of entity " + mutation.uuid(), () -> {
                    MandomEntityRestore.restoreRelationships(level, mutation.present());
                    sync(mutation);
                });
            }
        }
        complete &= takeBack("restore the blocks", blocks.inverse());
        complete &= takeBack("restore day time", () -> level.setDayTime(dayTime));
        return complete;
    }

    private void undo(Entity live, MandomEntitySnapshot present) {
        Entity entity = level.getEntity(present.uuid());
        List<ItemStack> over = new ArrayList<>();
        try {
            if (entity == null && present.copy() != null) {
                MandomEntityRestore.recreate(level, present, ProofItems.GO_BACK, over);
                return;
            }
            if (entity == null) {
                // a new Stand or shot would belong to nobody
                live.revive();
                if (!WorldCopies.addEntity(live)) {
                    throw new IllegalStateException("Could not bring " + present.typeId() + " " + present.uuid() + " back");
                }
                entity = live;
            }
            over.addAll(present.copy() != null
                    ? MandomEntityRestore.undo(level, entity, present, isPerforming(entity))
                    : MandomEntityRestore.applyFullSnapshot(level, entity, present));
        }
        finally {
            if (entity instanceof ServerPlayer player) {
                MandomMenu.giveBack(player, over);
            }
            else {
                WorldCopies.lay(level, present.position(), over);
            }
        }
    }

    private static boolean takeBack(String what, Runnable step) {
        return attempt("Could not {} while rolling back Mandom rewind", what, step);
    }

    // ---- once nothing takes it back

    /** The surroundings hear of the blocks, and what has no place any more is given back or lies down. */
    void finish() {
        String failed = "Mandom rewind committed, but could not {}";
        HistoryRuntime sessions = HistoryRuntime.of(level.getServer());
        for (Entity back : made) {
            plan.turnedBack().forEach((body, before) -> {
                if (sessions != null && before.equals(back.getUUID())) {
                    attempt(failed, "tell the marks that " + body + " is " + before + " again", () -> sessions.goesOnAs(body, back));
                }
            });
        }
        for (Runnable transfer : transfers) attempt(failed, "record a returned stack", transfer);
        attempt(failed, "tell the neighbours of the restored blocks", plan.blocks()::commit);
        attempt(failed, "fit the blocks at its edge to the restored ones", this::fitEdge);
        displaced.forEach((player, stacks) -> attempt(failed, "give " + player.getUUID() + " back all of " + stacks,
                () -> MandomMenu.giveBack(player, stacks)));
        for (Laid holder : laid) {
            attempt(failed, "lay down all of " + holder.stacks(), () -> WorldCopies.lay(level, holder.at(), holder.stacks()));
        }
    }

    /**
     * Blocks are written with the shapes they had, and those next to them had theirs then too. Only where one that changed
     * since stays as it is may the two not fit: a fence, a torch without its wall.
     */
    private void fitEdge() {
        Set<BlockPos> restored = new HashSet<>(plan.places());
        for (BlockPos pos : plan.rim()) {
            for (Direction direction : Direction.values()) {
                BlockPos beside = pos.relative(direction);
                if (restored.contains(beside) && level.isLoaded(pos)) {
                    level.neighborShapeChanged(direction, level.getBlockState(beside), pos, beside,
                            Block.UPDATE_CLIENTS, SHAPE_DEPTH);
                    level.neighborShapeChanged(direction.getOpposite(), level.getBlockState(pos), beside, pos,
                            Block.UPDATE_CLIENTS, SHAPE_DEPTH);
                }
            }
        }
    }

    private static boolean attempt(String message, String what, Runnable step) {
        try {
            step.run();
            return true;
        }
        catch (RuntimeException exception) {
            LOGGER.error(message, what, exception);
            return false;
        }
    }
}
