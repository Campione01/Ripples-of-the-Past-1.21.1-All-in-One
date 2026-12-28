package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import rotp.addons.twoh.overwrite.past.PastDeed.Blocks;
import rotp.addons.twoh.overwrite.past.PastDeed.Caught;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastDeed.Exploded;
import rotp.addons.twoh.overwrite.past.PastDeed.Killed;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;

/** The heavy things in a past, bodies and what blocks and boxes held, in bytes as the game counts a tag in memory. */
final class PastWeight {
    /** About what a stack takes; saving each one only to count it would cost more than it saves. */
    private static final int STACK_BYTES = 256;
    /** A place and the two states of a block. */
    private static final int CELL_BYTES = 16;

    private PastWeight() {}

    static int of(PastDeed deed) {
        return switch (deed) {
            case Killed killed -> body(killed.body());
            case Converted converted -> body(converted.body());
            case Exploded exploded -> crater(exploded.crater());
            case Caught caught -> crater(caught.crater());
            case Blocks blocks -> blocks.cells().contentBytes();
            case Thing thing when thing.whole() -> stacks(thing.stacks()) + stacks(thing.given());
            default -> 0;
        };
    }

    private static int body(Optional<PastBody> body) {
        return body.map(PastBody::bytes).orElse(0);
    }

    private static int crater(Optional<PastCrater> crater) {
        return crater.map(kept -> body(kept.burst()) + kept.cells().contentBytes() + kept.cells().count() * CELL_BYTES).orElse(0);
    }

    private static int stacks(List<ItemStack> stacks) {
        int bytes = 0;
        for (ItemStack stack : stacks) {
            bytes += STACK_BYTES;
            for (ItemStack held : stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems()) {
                bytes += STACK_BYTES + held.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).getSlots() * STACK_BYTES;
            }
        }
        return bytes;
    }

    /** The same without its heavy things: the words stay. A chest without them comes back empty, and a blast not at all. */
    static PastDeed without(PastDeed deed) {
        return switch (deed) {
            case Killed killed -> new Killed(killed.dear(), Optional.empty());
            case Converted converted -> new Converted(converted.former(), converted.cause(), Optional.empty());
            case Exploded exploded -> new Exploded(exploded.blast(), Optional.empty());
            case Caught caught -> new Caught(caught.blast(), caught.health(), caught.golden(), Optional.empty());
            case Blocks blocks -> new Blocks(blocks.work(), without(blocks.cells()));
            case Thing thing -> new Thing(thing.act(), plain(thing.stacks()), List.of(), plain(thing.given()), false);
            default -> deed;
        };
    }

    private static List<ItemStack> plain(List<ItemStack> stacks) {
        return stacks.stream().map(stack -> new ItemStack(stack.getItem(), stack.getCount())).toList();
    }

    private static PastCells without(PastCells cells) {
        return new PastCells(cells.dimension(), List.copyOf(cells.cells().stream()
                .map(cell -> new PastCells.Cell(cell.pos(), cell.before(), cell.after(), Optional.empty())).toList()));
    }

    /** Without the bodies and the craters only; the very same when there are none. */
    static PastDeed withoutBodies(PastDeed deed) {
        return deed instanceof Blocks || deed instanceof Thing || of(deed) == 0 ? deed : without(deed);
    }
}
