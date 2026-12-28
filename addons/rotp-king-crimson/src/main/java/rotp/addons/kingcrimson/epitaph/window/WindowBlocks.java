package rotp.addons.kingcrimson.epitaph.window;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import rotp.addons.kingcrimson.epitaph.window.WindowJournal.Participant;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;

/**
 * The blocks the participants of one window changed, each as it was before and as they left it, with everything in it.
 * They are copies of the core, so a block of another mod is no exception, whatever the game can save of it.
 */
final class WindowBlocks {
    /** A block as it was before the first participant changed it, and as the last one left it. */
    static final class Entry {
        final BlockCopy old;
        /** Whatever is different from this now, somebody else did. */
        BlockCopy left;
        final Set<Participant> by = new LinkedHashSet<>();
        /** What others put into it since. It is nobody's of the window, so it is not undone. */
        final List<ItemStack> others = new ArrayList<>();
        /** Others took something out of it, and nobody knows where that is. */
        boolean robbed;

        private Entry(BlockCopy old) {
            this.old = old;
            this.left = old;
        }

        BlockPos pos() {
            return old.pos();
        }
    }

    private final ServerLevel level;
    private final Map<BlockPos, Entry> entries = new LinkedHashMap<>();
    /** Those that whoever acts now has a hand in. */
    private final Set<Entry> changing = new LinkedHashSet<>();
    /**
     * A block with something in it that whoever acts now has clicked, as it was then: a bookshelf or a jukebox has already
     * taken what it is given when the game hears of it.
     */
    @Nullable
    private BlockCopy clicked;

    WindowBlocks(ServerLevel level) {
        this.level = level;
    }

    Collection<Entry> entries() {
        return Collections.unmodifiableCollection(entries.values());
    }

    @Nullable
    Entry at(BlockPos pos) {
        return entries.get(pos);
    }

    /** Whoever acts now has clicked this block. */
    void click(BlockPos pos) {
        clicked = !begin(pos) && level.getBlockState(pos).hasBlockEntity() ? take(pos, null) : null;
    }

    /**
     * Whoever acts now is about to do something to this block, or it does something by itself on their account.
     *
     * @return false for one that no participant has changed yet
     */
    boolean begin(BlockPos pos) {
        Entry entry = entries.get(pos);
        if (entry != null && changing.add(entry)) {
            look(entry);
        }
        return entry != null;
    }

    /**
     * This participant is about to change the block or what is in it.
     *
     * @return false if the block cannot be written down, so that nobody could put it back
     */
    boolean changing(BlockPos pos, Participant by) {
        if (level.isOutsideBuildHeight(pos)) {
            return true;
        }
        if (!begin(pos)) {
            // As the change itself does in a moment.
            level.getChunkAt(pos);
            open(isClicked(pos) ? clicked : take(pos, null));
        }
        return changes(pos, by);
    }

    /**
     * What is in the block has changed by the hand of this participant.
     *
     * @return false if nobody wrote down what was in it before
     */
    boolean contentsChanged(BlockPos pos, Participant by) {
        if (isClicked(pos) && !entries.containsKey(pos)) {
            open(clicked);
        }
        return changes(pos, by);
    }

    private boolean isClicked(BlockPos pos) {
        return clicked != null && clicked.pos().equals(pos);
    }

    private void open(@Nullable BlockCopy old) {
        if (old != null) {
            entries.put(old.pos(), new Entry(old));
        }
    }

    private boolean changes(BlockPos pos, Participant by) {
        Entry entry = entries.get(pos);
        if (entry == null) {
            return false;
        }
        entry.by.add(by);
        changing.add(entry);
        return true;
    }

    /** Whoever acted is done, and it shows how they left the blocks. */
    void settle() {
        clicked = null;
        if (changing.isEmpty()) {
            return;
        }
        for (Entry entry : changing) {
            BlockCopy now = take(entry.pos(), entry.left);
            if (now == entry.old) {
                // It was about to change and never did.
                entries.remove(entry.pos());
            } else if (now != null) {
                entry.left = now;
            }
        }
        changing.clear();
    }

    /**
     * Counts what others did since the last participant left the block.
     *
     * @return whether the block itself still is the one that was left
     */
    boolean look(Entry entry) {
        BlockCopy left = entry.left;
        BlockCopy now = take(entry.pos(), left);
        if (now != null && now != left) {
            entry.others.addAll(now.itemsBeyond(left, level.registryAccess(), ProofItems.STAY));
            entry.robbed |= !left.itemsBeyond(now, level.registryAccess(), ProofItems.STAY).isEmpty();
            entry.left = now;
        }
        return now != null && now.state() == left.state();
    }

    @Nullable
    private BlockCopy take(BlockPos pos, @Nullable BlockCopy last) {
        return WindowJournal.unheard(() -> WorldCopies.takeBlock(level, pos, last));
    }
}
