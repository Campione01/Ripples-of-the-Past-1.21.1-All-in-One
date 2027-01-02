package rotp.addons.kingcrimson.epitaph.window;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Made;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Participant;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Touched;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.StandHands;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldCopies.MadeEntity;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.uniqueness.AppearedStandsData;

/**
 * Carries out what the check found possible, all of it or nothing: what they made goes, the blocks and what they touched
 * are as before, and then they themselves. How to take a step back is noted before the step is taken.
 */
final class PullBackCommit {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final WindowJournal journal;
    private final ServerLevel level;
    private final PullBackCheck checked;
    private final List<Runnable> undo = new ArrayList<>();
    /** What nobody can take back, so it waits until every step is done: items are given out, neighbours hear of it. */
    private final List<Runnable> afterwards = new ArrayList<>();
    private int steps;

    PullBackCommit(WindowJournal journal, PullBackCheck checked) {
        this.journal = journal;
        this.level = journal.level;
        this.checked = checked;
    }

    /** @return false if a step threw: then all was taken back */
    boolean run() {
        try {
            commit();
        }
        catch (RuntimeException failure) {
            // A warning: the game goes on, with what everybody did left real.
            LOGGER.warn("Epitaph[pull-back] {}: a step of the pull-back threw; it is taken back and nobody is pulled back",
                    journal.name, failure);
            for (int step = undo.size() - 1; step >= 0; step--) {
                attempt("a step could not be taken back", undo.get(step));
            }
            return false;
        }
        for (Runnable last : afterwards) {
            attempt("everybody is back, but something of what comes after that failed", last);
        }
        return true;
    }

    private void attempt(String failed, Runnable work) {
        try {
            work.run();
        }
        catch (RuntimeException failure) {
            LOGGER.warn("Epitaph[pull-back] {}: {}", journal.name, failed, failure);
        }
    }

    // A user is a participant before their Stand.
    private void commit() {
        getOff();
        checked.made().forEach((thing, now) -> {
            step();
            takeOut(thing, now);
        });
        if (!checked.blocks().isEmpty()) {
            step();
            putBlocksBack();
        }
        for (Touched thing : checked.touched()) {
            step();
            putBack(thing);
        }
        for (Participant participant : checked.participants()) {
            step();
            putBack(participant);
        }
        for (Participant participant : checked.participants()) {
            seat(participant.entity, participant.snapshot.vehicle());
        }
        journal.appeared.forEach((row, by) -> {
            if (!by.hole) {
                afterwards.add(() -> AppearedStandsData.get(level.getServer()).removeRecord(row));
            }
        });
    }

    private void step() {
        if (++steps == PullBack.failAtStep) {
            throw new IllegalStateException("a step of the pull-back fails, as a test asked");
        }
    }

    // ---- seats

    // Getting off moves a rider, so it comes before anybody gets their place.
    private void getOff() {
        for (Participant participant : checked.participants()) {
            Entity seat = participant.entity.getVehicle();
            if (seat != null && seat != participant.snapshot.vehicle()) {
                undo.add(() -> seat(participant.entity, seat));
                participant.entity.stopRiding();
            }
        }
    }

    // A vehicle that is gone may have been made again.
    private void seat(Entity rider, @Nullable Entity vehicle) {
        Entity there = vehicle != null && vehicle.isRemoved() ? level.getEntity(vehicle.getUUID()) : vehicle;
        if (there != null && !rider.isRemoved() && rider.getVehicle() != there) {
            rider.startRiding(there, true);
        }
    }

    // ---- what participants made

    private void takeOut(Made thing, EntityCopy now) {
        Entity entity = thing.entity;
        if (entity.isRemoved()) {
            // Another one took it along.
            return;
        }
        Vec3 at = entity.position();
        if (entity instanceof StandEntity stand && powerOf(stand) != null) {
            LivingEntity user = stand.getUser();
            StandHands hands = StandHands.of(stand);
            undo.add(() -> WorldCopies.lay(level, at, hands.giveTo(summonAgain(stand, user), level.registryAccess(), ProofItems.GO_BACK)));
            unsummon(stand);
            hands.stacks().forEach(stack -> layLater(at, StandProofHistory.looseStacks(stack)));
            return;
        }
        layLater(at, PullBackCheck.addedByOthers(thing.cargo, entity));
        undoTo(entity, now);
        layLater(at, WorldCopies.takeOut(entity));
    }

    // ---- blocks

    private void putBlocksBack() {
        BlockRestore restore = WorldCopies.prepareBlocks(level, checked.blocks().stream().map(entry -> entry.old).toList(), ProofItems.STAY);
        if (!restore.ready()) {
            throw new IllegalStateException("chunks of the window are not loaded: " + restore.unloaded());
        }
        AtomicRollbackJournal.Entry write = restore.asJournalEntry("epitaph_window_blocks");
        undo.add(write.inverse());
        write.apply().run();
        if (restore.leftOut() > 0) {
            throw new IllegalStateException(restore.leftOut() + " blocks of the window could not be put back");
        }
        afterwards.add(restore::commit);
        checked.blocks().forEach(entry -> layLater(Vec3.atCenterOf(entry.pos()), entry.others));
    }

    // ---- what they did something to

    private void putBack(Touched thing) {
        Entity present = checked.presentOf(thing);
        layLater(thing.at, PullBackCheck.addedByOthers(thing.cargo, present));
        MadeEntity back;
        if (present == null) {
            back = make(thing.was, ProofItems.STAY);
            undo.add(() -> WorldCopies.takeOut(back.entity()));
            back.entity().noPhysics = thing.noPhysics;
            if (!WorldCopies.addEntity(back.entity()) && !back.entity().isRemoved()) {
                throw new IllegalStateException("what a participant took out of the world was not taken back in: " + back.entity());
            }
            tellOfItsTurns(back.entity());
        } else {
            EntityCopy now = WorldCopies.takeEntity(present);
            if (now == null) {
                throw new IllegalStateException("what a participant touched cannot be written down any more: " + present);
            }
            undoTo(present, now);
            back = WorldCopies.putBack(present, thing.was, ProofItems.STAY);
            back.entity().noPhysics = thing.noPhysics;
        }
        layLater(thing.at, back.over());
    }

    // ---- they themselves

    private void putBack(Participant participant) {
        Entity entity = participant.entity;
        if (entity instanceof StandEntity stand) {
            putBack(participant, stand);
            return;
        }
        if (!entity.isRemoved()) {
            WindowSnapshot now = WindowSnapshot.of(entity);
            undo.add(() -> give(entity, now.restore(entity, ProofItems.GO_BACK)));
            List<ItemStack> over = participant.snapshot.restore(entity, ProofItems.STAY);
            afterwards.add(() -> give(entity, over));
            return;
        }
        // Under the number it had: its track goes by that.
        MadeEntity back = make(participant.snapshot.copyOf(entity), ProofItems.STAY);
        undo.add(() -> {
            WorldCopies.takeOut(back.entity());
            participant.entity = entity;
        });
        back.entity().setId(entity.getId());
        back.entity().noPhysics = participant.snapshot.noPhysics();
        enter(back.entity());
        participant.entity = back.entity();
        tellOfItsTurns(back.entity());
        layLater(back.entity().position(), back.over());
    }

    // A mark set or a place noted in the window may know the creature by what it had been turned into.
    private void tellOfItsTurns(Entity back) {
        HistoryRuntime marks = HistoryRuntime.of(level.getServer());
        for (UUID body = journal.turns.get(back.getUUID()); body != null && marks != null; body = journal.turns.get(body)) {
            UUID former = body;
            afterwards.add(() -> marks.goesOnAs(former, back));
        }
    }

    // A Stand is its user: out again if it was taken back in the window, and from here its track has its place.
    private void putBack(Participant participant, StandEntity stand) {
        LivingEntity user = participant.owner != null && participant.owner.entity instanceof LivingEntity owner ? owner : stand.getUser();
        StandEntity out = stand;
        if (stand.isRemoved() || stand.getUser() != user) {
            if (!stand.isRemoved()) {
                // It is still that of the user who died, in whose place there is another now.
                StandHands hands = StandHands.of(stand);
                undo.add(() -> WorldCopies.lay(level, stand.position(), hands.stacks()));
                layLater(stand.position(), WorldCopies.takeOut(stand));
            }
            StandEntity again = summonAgain(stand, user);
            if (again == null) {
                throw new IllegalStateException("a Stand that was out at the press could not be summoned again");
            }
            undo.add(() -> {
                unsummon(again);
                participant.entity = stand;
            });
            participant.entity = again;
            out = again;
        } else {
            StandHands now = StandHands.of(stand);
            undo.add(() -> give(user, now.giveTo(stand, level.registryAccess(), ProofItems.GO_BACK)));
        }
        List<ItemStack> over = participant.snapshot.hands().giveTo(out, level.registryAccess(), ProofItems.STAY);
        afterwards.add(() -> give(user, over));
    }

    // ---- a Stand and its power

    /** The power that has this Stand out; null if none has. */
    @Nullable
    private static StandPower powerOf(StandEntity stand) {
        StandPower power = stand.getUser() != null ? StandPower.get(stand.getUser()) : null;
        return power != null && power.getSummonedStandEntity() == stand && power.getPowerType() instanceof EntityStandType ? power : null;
    }

    // Its power takes it back, which then knows that it has none out. Nothing falls from its hands.
    private void unsummon(StandEntity stand) {
        StandPower power = powerOf(stand);
        StandHands.EMPTY.giveTo(stand, level.registryAccess(), ProofItems.GO_BACK);
        ((EntityStandType) power.getPowerType()).forceUnsummon(stand.getUser(), power);
    }

    @Nullable
    private static StandEntity summonAgain(StandEntity old, @Nullable LivingEntity user) {
        StandPower power = user != null ? StandPower.get(user) : null;
        if (power == null || !(power.getPowerType() instanceof EntityStandType type)) {
            return null;
        }
        if (power.isSummoned()) {
            type.forceUnsummon(user, power);
        }
        boolean made = type.summon(user, power, stand -> {
            stand.setId(old.getId());
            stand.setUUID(old.getUUID());
            stand.moveTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), old.getXRot());
            if (old.isArmsOnlyMode()) {
                stand.setArmsOnlyMode(old.showArm(InteractionHand.MAIN_HAND), old.showArm(InteractionHand.OFF_HAND));
            }
        }, false);
        StandEntity stand = made ? power.getSummonedStandEntity() : null;
        if (stand == null) {
            return null;
        }
        type.finalizeStandSummonFromAction(user, power, stand, true);
        stand.summonLockTicks = 0;
        if (stand.isAddedToLevel() && !stand.isRemoved()) {
            return stand;
        }
        type.forceUnsummon(user, power);
        return null;
    }

    // ---- for every step

    // Notes how to have this entity as it is now, whether it will be another object by then or gone.
    private void undoTo(Entity entity, EntityCopy now) {
        int id = entity.getId();
        boolean noPhysics = entity.noPhysics;
        undo.add(() -> {
            Entity there = WorldCopies.findEntity(level.getServer(), now);
            MadeEntity again = there != null ? WorldCopies.putBack(there, now, ProofItems.GO_BACK) : make(now, ProofItems.GO_BACK);
            again.entity().noPhysics = noPhysics;
            if (there == null) {
                again.entity().setId(id);
                enter(again.entity());
            }
            WorldCopies.lay(level, again.entity().position(), again.over());
        });
    }

    private MadeEntity make(EntityCopy copy, ProofItems proofItems) {
        MadeEntity made = WorldCopies.makeEntity(level, copy, proofItems);
        if (made == null) {
            throw new IllegalStateException("an entity could not be made again: " + copy.data().getString("id"));
        }
        return made;
    }

    private static void enter(Entity made) {
        if (!WorldCopies.addEntity(made)) {
            throw new IllegalStateException("an entity that was made again was not taken into the level: " + made);
        }
    }

    private void layLater(Vec3 at, List<ItemStack> stacks) {
        if (!stacks.isEmpty()) {
            afterwards.add(() -> WorldCopies.lay(level, at, stacks));
        }
    }

    private void give(@Nullable Entity to, List<ItemStack> stacks) {
        if (to instanceof ServerPlayer player) {
            stacks.forEach(stack -> player.getInventory().placeItemBackInInventory(stack, false));
        } else if (to != null) {
            WorldCopies.lay(level, to.position(), stacks);
        }
    }
}
