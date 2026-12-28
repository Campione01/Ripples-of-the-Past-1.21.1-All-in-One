package rotp.addons.twoh.overwrite.rewind;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal.Drop;
import rotp.addons.twoh.overwrite.rewind.WrittenAgain.Rewound;
import rotp.addons.twoh.overwrite.undo.PlacedBlocks;
import rotp.addons.twoh.realm.RealmRewind;
import rotp.core.api.history.SilentBlocks;

/**
 * Puts blocks back that this Stand gave to single cells and that were broken since, once another power has turned the world
 * around them back. It leaves these cells as they are now, the holes in them as well, but what was mined there goes with its
 * rewind, off the ground and out of the bags of those who go back. Whoever does not go back may have it twice then. A block
 * that held something comes back empty: the rewind itself accounts for the contents. Server thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class MinedCells {
    /** What Mandom calls itself. It leaves what was mined out of such a cell with whoever has it. */
    private static final ResourceLocation MANDOM = ResourceLocation.fromNamespaceAndPath("rotp_mandom", "time_rewind");
    /** They say that something is in the block. One that went on saying so while it is empty would never take anything again. */
    private static final List<BooleanProperty> FILLED = Stream.concat(Stream.of(LecternBlock.HAS_BOOK, JukeboxBlock.HAS_RECORD),
            ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.stream()).toList();

    private MinedCells() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeDrops(BlockDropsEvent event) {
        TwohRewindJournal.noteDrops(event.getLevel(), event.getPos(), event.getState(), event.getDrops());
    }

    /** Another power has turned the world back. While it is told of; the blocks are put back at the safe point. */
    static void rewound(Rewound rewound) {
        ServerLevel level = rewound.level();
        List<BlockPos> stay = new ArrayList<>();
        for (BlockPos pos : TwohRewindJournal.givenSince(level, rewound.momentGameTime())) {
            if (!rewound.reached().test(pos)) continue;
            if (rewound.wentBack(pos)) {
                TwohRewindJournal.readAgain(level, pos);
            } else if (!RealmRewind.leavesBlock(level, pos, rewound.momentGameTime(), rewound.rewinder())) {
                // Nothing went back around a cell in an open arena: whoever made a hole there has what was in it.
                stay.add(pos);
            }
        }
        boolean keepsMined = MANDOM.equals(rewound.rewinder().source());
        WrittenAgain.atSafePoint(level, stay, Function.identity(), false, (there, loaded) -> fill(there, loaded, keepsMined));
    }

    /** @param keepsMined whether whoever has mined one of the blocks keeps what fell for it */
    private static void fill(ServerLevel level, List<BlockPos> cells, boolean keepsMined) {
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (BlockPos pos : cells) {
            var given = TwohRewindJournal.given(level, pos);
            BlockState now = level.getBlockState(pos);
            if (given == null || !TwohRewindJournal.isEmpty(now)
                    || (keepsMined ? !given.drops().isEmpty() : lieAbout(level, given.drops()))) continue;
            if (put(level, pos, given.block())) before.put(pos, now);
        }
        PlacedBlocks.wake(level, before);
    }

    /** One that breaks off, as another mod's can, does not keep the others away. */
    private static boolean put(ServerLevel level, BlockPos pos, BlockState block) {
        BlockState empty = block;
        for (BooleanProperty filled : FILLED) empty = empty.trySetValue(filled, false);
        try {
            if (!SilentBlocks.set(level, pos, empty)) return false;
        } catch (RuntimeException failure) {
            LogUtils.getLogger().error("[TWOH-OVERWRITE] {} at {} in {} was broken before a rewind and could not be put back", block,
                    pos.toShortString(), level.dimension().location(), failure);
            return false;
        }
        TwohRewindJournal.readAgain(level, pos);
        return true;
    }

    /** Whether all that fell for a block is still there for somebody to pick up. */
    private static boolean lieAbout(ServerLevel level, List<Drop> drops) {
        return !drops.isEmpty() && drops.stream().allMatch(drop -> level.getEntity(drop.thing()) instanceof ItemEntity thing
                && thing.isAlive() && thing.getItem().getCount() >= drop.count());
    }
}
