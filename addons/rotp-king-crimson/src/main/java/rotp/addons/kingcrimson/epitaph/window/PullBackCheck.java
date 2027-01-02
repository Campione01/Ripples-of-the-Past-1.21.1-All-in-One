package rotp.addons.kingcrimson.epitaph.window;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Made;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Participant;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Touched;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.copy.OutsideContents;

/**
 * Looks, before anything is put back, whether all that a participant did in a closed window can be undone. Who fails is a
 * hole, and holes pull holes: who shares a block or an entity with one who is not pulled back is not pulled back either.
 * But for chunks that are loaded, nothing in the world changes.
 */
final class PullBackCheck {
    private final WindowJournal journal;
    private final ServerLevel level;
    /** What of the journal nobody can undo, and why: an entry of a block, an entity that was touched or made. */
    private final Map<Object, String> stuck = new IdentityHashMap<>();
    /** What participants made and is still there, as it is now. */
    private final Map<Made, EntityCopy> remains = new IdentityHashMap<>();
    private List<WindowBlocks.Entry> blocks = List.of();

    PullBackCheck(WindowJournal journal) {
        this.journal = journal;
        this.level = journal.level;
        journal.blocks.entries().forEach(this::check);
        journal.touched.values().forEach(this::check);
        journal.made.values().forEach(this::check);
        do {
            findHoles();
        }
        while (findStuckBlocks());
        remains.keySet().removeIf(thing -> thing.owner.hole);
    }

    // ---- what is to be put back

    List<Participant> participants() {
        return journal.participants().stream().filter(participant -> !participant.hole).toList();
    }

    List<WindowBlocks.Entry> blocks() {
        return blocks;
    }

    List<Touched> touched() {
        return journal.touched.values().stream().filter(thing -> !anyHole(thing.by)).toList();
    }

    /** What is to go, each with a copy to bring it back if the pull-back fails. */
    Map<Made, EntityCopy> made() {
        return Collections.unmodifiableMap(remains);
    }

    /** The entity as it is in the world now, which may be another object; null if it is gone. */
    @Nullable
    Entity presentOf(Touched thing) {
        return thing.entity.isRemoved() ? WorldCopies.findEntity(level.getServer(), thing.was) : thing.entity;
    }

    /** What others put into a cart or a boat since it was written down. */
    static List<ItemStack> addedByOthers(@Nullable List<ItemStack> cargo, @Nullable Entity now) {
        List<ItemStack> holds = now != null ? WindowJournal.cargoOf(now) : null;
        return cargo != null && holds != null ? OutsideContents.beyond(holds, cargo) : List.of();
    }

    // ---- what cannot be undone, whoever did it

    private void check(WindowBlocks.Entry entry) {
        if (anyHole(entry.by)) {
            return;
        }
        level.getChunkAt(entry.pos());
        if (journal.isExempt(entry.pos())) {
            stuck.put(entry, "no rewind reaches a block he changed, at " + entry.pos().toShortString());
        } else if (!journal.blocks.look(entry)) {
            stuck.put(entry, "a block he changed was changed again, at " + entry.pos().toShortString());
        } else if (entry.robbed) {
            stuck.put(entry, "something was taken out of a block he changed, at " + entry.pos().toShortString());
        }
    }

    private void check(Touched thing) {
        level.getChunkAt(BlockPos.containing(thing.at));
        Entity now = presentOf(thing);
        if (journal.isExempt(thing.entity)) {
            stuck.put(thing, "no rewind reaches what he touched: " + WindowJournal.describe(thing.entity));
        } else if (now == null) {
            if (!WorldCopies.canMake(level, thing.was)) {
                stuck.put(thing, "what he took out of the world cannot be made again: " + WindowJournal.describe(thing.entity));
            }
        } else if (now.level() != level) {
            stuck.put(thing, "what he touched left the level: " + WindowJournal.describe(now));
        } else if (robbed(thing.cargo, now)) {
            stuck.put(thing, "something was taken out of what he touched: " + WindowJournal.describe(now));
        }
    }

    private void check(Made thing) {
        Entity now = thing.entity;
        if (now.isRemoved() || now.level() != level) {
            return;
        }
        EntityCopy copy = WorldCopies.takeEntity(now);
        if (journal.isExempt(now)) {
            stuck.put(thing, "no rewind reaches what he made: " + WindowJournal.describe(now));
        } else if (copy == null) {
            stuck.put(thing, "what he made cannot be written down: " + WindowJournal.describe(now));
        } else if (robbed(thing.cargo, now)) {
            stuck.put(thing, "something was taken out of what he made: " + WindowJournal.describe(now));
        } else {
            remains.put(thing, copy);
        }
    }

    // One that was opened for the first time meanwhile had its loot rolled, and whoever did it may have it.
    private static boolean robbed(@Nullable List<ItemStack> cargo, Entity now) {
        List<ItemStack> holds = WindowJournal.cargoOf(now);
        return holds != null && (cargo == null || !OutsideContents.beyond(cargo, holds).isEmpty());
    }

    // ---- who is not pulled back

    private void findHoles() {
        boolean found = true;
        while (found) {
            found = false;
            for (Participant participant : journal.participants()) {
                String why = participant.hole ? null : fault(participant);
                if (why != null) {
                    journal.hole(participant, why);
                    found = true;
                }
            }
        }
    }

    // Asked for all that are left together, because a block that stands in two places goes back as one or not at all.
    private boolean findStuckBlocks() {
        blocks = journal.blocks.entries().stream().filter(entry -> !anyHole(entry.by)).toList();
        Set<BlockCopy> returnable = Collections.newSetFromMap(new IdentityHashMap<>());
        returnable.addAll(WorldCopies.returnable(level, blocks.stream().map(entry -> entry.old).toList(), ProofItems.STAY));
        boolean found = false;
        for (WindowBlocks.Entry entry : blocks) {
            if (!returnable.contains(entry.old)) {
                stuck.put(entry, "a block he changed cannot be put back, at " + entry.pos().toShortString());
                found = true;
            }
        }
        return found;
    }

    // Why this participant cannot be pulled back, null when he can.
    @Nullable
    private String fault(Participant participant) {
        if (participant.owner != null && participant.owner.hole) {
            return "whose it is is not pulled back";
        }
        String why = faultOfBody(participant);
        if (why != null) {
            return why;
        }
        for (Made thing : journal.made.values()) {
            if (thing.owner == participant && (stuck.containsKey(thing) || !remains.containsKey(thing) && !goneRightly(thing))) {
                return stuck.getOrDefault(thing, "what he made is gone by another hand: " + WindowJournal.describe(thing.entity));
            }
        }
        for (Made thing : journal.staying) {
            if (thing.users.contains(participant)) {
                return "he used what one who is not pulled back made: " + WindowJournal.describe(thing.entity);
            }
        }
        for (WindowBlocks.Entry entry : journal.blocks.entries()) {
            if (entry.by.contains(participant) && (stuck.containsKey(entry) || anyHole(entry.by))) {
                return stuck.getOrDefault(entry, "he changed a block with one who is not pulled back, at " + entry.pos().toShortString());
            }
        }
        for (Touched other : journal.touched.values()) {
            if (other.by.contains(participant) && (stuck.containsKey(other) || anyHole(other.by))) {
                return stuck.getOrDefault(other,
                        "he touched what one who is not pulled back touched: " + WindowJournal.describe(other.entity));
            }
        }
        return null;
    }

    @Nullable
    private String faultOfBody(Participant participant) {
        Entity entity = participant.entity;
        if (entity instanceof ServerPlayer player) {
            if (player.isRemoved() || !player.isAlive() || player.level() != level || player.hasDisconnected()) {
                return "he is dead or gone";
            }
            return player.containerMenu != player.inventoryMenu ? "he has a container open" : null;
        }
        if (entity instanceof StandEntity) {
            // Taken back in the window, it is summoned again.
            return entity.isRemoved() || entity.level() == level ? null : "it left the level";
        }
        if (!entity.isRemoved()) {
            return entity.level() == level ? null : "it left the level";
        }
        EntityCopy copy = participant.snapshot.copyOf(entity);
        if (!entity.getRemovalReason().shouldDestroy() || WorldCopies.findEntity(level.getServer(), copy) != null) {
            return "it left the level";
        }
        return WorldCopies.canMake(level, copy) ? null : "it is gone and cannot be made again";
    }

    // One that was turned into another goes on as that one, which is looked at for itself.
    private boolean goneRightly(Made thing) {
        return thing.entity.isRemoved() && (thing.goneBy != null && !thing.goneBy.hole
                || journal.turns.containsKey(thing.entity.getUUID()));
    }

    private static boolean anyHole(Collection<Participant> those) {
        return those.stream().anyMatch(one -> one.hole);
    }
}
