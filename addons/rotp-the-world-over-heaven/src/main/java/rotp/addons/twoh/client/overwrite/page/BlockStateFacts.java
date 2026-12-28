package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.line.LineClass;
import rotp.addons.twoh.client.overwrite.page.WrittenStates.Entry;
import rotp.addons.twoh.overwrite.blockstate.BlockFact;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How the block he looks at is right now: each {@link BlockFact} of it that can become something else. All of that can be
 * seen on the block, so it is told only where he has written it. Of a block that can be opened what he comes for is inside:
 * how it stands is for the book alone, until he has written that.
 */
final class BlockStateFacts implements FactPart {
    @Override
    public void tell(PageFacts.Look look) {
        BlockPos pos = look.pos();
        if (pos != null) {
            for (BlockFact fact : BlockFact.values()) {
                OpDef op = look.any(fact.operation());
                if (op != null && (!look.canBeOpened() || look.recorded(fact.operation()))) {
                    tell(look, pos, fact, op);
                }
            }
        }
    }

    private static void tell(PageFacts.Look look, BlockPos pos, BlockFact fact, OpDef op) {
        BlockState state = state(look.session(), pos);
        if (fact.choices(state).isEmpty()) {
            return;
        }
        String now = fact.now(state);
        Component says = says(fact, op, now);
        PageFacts.Telling it = look.fact("state/" + fact.id(), says).usual(true);
        String[] back = {null};
        it.records(entry -> {
            back[0] = original(entry);
            it.was(back[0] == null || back[0].equals(now) ? null : says(fact, op, back[0]));
            // somebody can have turned it since
            return says;
        }, fact.operation());
        if (!Turned.words(fact, state, back[0]).isEmpty()) {
            it.way(LineClass.STATUS, fact.operation(), any -> new Turned(look, op, pos, fact, back[0]));
        }
        it.tell();
    }

    private static BlockState state(PageSession session, BlockPos pos) {
        Level level = session.level();
        return level == null ? Blocks.AIR.defaultBlockState() : level.getBlockState(pos);
    }

    /** What was true before he wrote on it: its place among the options is sent as the record's amount. */
    @Nullable
    private static String original(Entry entry) {
        List<OwModel.Option> options = entry.op() == null ? List.of() : entry.op().options();
        int place = (int) entry.record().amount();
        return place < 0 || place >= options.size() ? null : options.get(place).id();
    }

    /** {@code word} null: it stands between two of the words. A number or a side of the world does not say what it is about. */
    private static Component says(BlockFact fact, OpDef op, @Nullable String word) {
        return word == null ? PageFacts.NOTHING : fact == BlockFact.COUNT || fact == BlockFact.FACING
                ? PageFacts.set(op.name(), PageFacts.option(op, word)) : PageFacts.option(op, word);
    }

    // ---------------------------------------------------------------------------------------------- what it can become
    /** The block with another word true of it. */
    private static final class Turned extends LineDraft.Options {
        private final PageSession session;
        private final BlockPos pos;
        private final BlockFact fact;
        @Nullable
        private final String free;
        private BlockState state;

        /** {@code free}: the word that the way back leads to, at no price; null for none. */
        Turned(PageFacts.Look look, OpDef op, BlockPos pos, BlockFact fact, @Nullable String free) {
            this(look, op, pos, fact, free, state(look.session(), pos));
        }

        private Turned(PageFacts.Look look, OpDef op, BlockPos pos, BlockFact fact, @Nullable String free, BlockState state) {
            super(look.ops(), look.draft(op), words(fact, state, free), first(fact, state, words(fact, state, free)));
            session = look.session();
            this.pos = pos;
            this.fact = fact;
            this.free = free;
            this.state = state;
        }

        /** What can be written on it: not what it is, nor what it is again by the way back. */
        static List<String> words(BlockFact fact, BlockState state, @Nullable String free) {
            String now = fact.now(state);
            return fact.choices(state).stream().filter(word -> !word.equals(now) && !word.equals(free)).toList();
        }

        /** The next way round for what faces somewhere, else the most it can be, or the least of what is that already. */
        private static String first(BlockFact fact, BlockState state, List<String> words) {
            int now = fact.words().indexOf(fact.now(state));
            return fact == BlockFact.FACING
                    ? words.stream().filter(word -> fact.words().indexOf(word) > now).findFirst().orElse(words.getFirst())
                    : now == 0 ? words.getLast() : words.getFirst();
        }

        @Override
        Component says(String option) {
            return BlockStateFacts.says(fact, draft.op(), option);
        }

        /** The block can have changed under his hand. */
        @Override
        void refresh() {
            super.refresh();
            BlockState now = state(session, pos);
            List<String> open = words(fact, now, free);
            // with nothing left to write, the line goes with the next look
            if (now != state && !open.isEmpty()) {
                state = now;
                open(open, open.contains(chosen()) ? chosen() : first(fact, now, open));
            }
        }
    }
}
