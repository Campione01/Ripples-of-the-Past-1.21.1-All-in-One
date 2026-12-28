package rotp.addons.twoh.overwrite.block;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Cell;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Property;
import rotp.addons.twoh.overwrite.block.BlockPropertyData.Write;

/** What the block hooks cost a block, counted by how often the records' code reads its position. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PropertyCostGameTests {
    private static final int ROUNDS = 10;

    private PropertyCostGameTests() {}

    @GameTest(template = "empty", batch = "twohBlockCostEmpty")
    public static void aLevelWithoutRecordsIsNotSearched(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = BlockPropertyData.get(level);
        var others = setAside(data);
        try {
            var pos = new CountedPos(helper.absolutePos(new BlockPos(2, 2, 2)));
            for (Property property : Property.values()) {
                // A level that has had records must be as cheap as one that never had any.
                var record = record(property, pos);
                data.write(record);
                data.remove(record.id());
            }
            pos.reads = 0;
            for (int round = 0; round < ROUNDS; round++) {
                touch(level, pos);
            }
            helper.assertTrue(pos.reads == 0, "Without a record " + ROUNDS + " block updates searched the records " + pos.reads + " times");
        } finally {
            others.forEach(data::write);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlockCostElsewhere")
    public static void aChunkWithoutRecordsIsNotSearchedByCell(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = BlockPropertyData.get(level);
        BlockPos here = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos elsewhere = here.offset(64, 0, 0);
        var others = setAside(data);
        var records = Stream.of(Property.values()).map(property -> record(property, elsewhere)).toList();
        records.forEach(data::write);
        try {
            var pos = new CountedPos(here);
            for (int round = 0; round < ROUNDS; round++) {
                touch(level, pos);
            }
            helper.assertTrue(pos.cells == 0, "With records only in another chunk " + ROUNDS + " block updates searched "
                    + pos.cells + " times for their cell");
            for (Property property : Property.values()) {
                helper.assertTrue(data.contains(property, elsewhere) && !data.contains(property, here)
                        && data.at(property, elsewhere, Blocks.STONE) != null && data.at(property, elsewhere, Blocks.DIRT) == null
                        && !data.contains(property, elsewhere.above()), "The record of " + property + " is not found at its cell alone");
            }
        } finally {
            records.forEach(record -> data.remove(record.id()));
            others.forEach(data::write);
        }
        helper.succeed();
    }

    /** Other tests may leave records of their own in this level. */
    private static List<Write> setAside(BlockPropertyData data) {
        var others = data.records().toList();
        others.forEach(record -> data.remove(record.id()));
        return others;
    }

    @GameTest(template = "empty", batch = "twohBlockCostShared")
    public static void oneCellKeepsItsOtherRecordsWhenOneGoes(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = BlockPropertyData.get(level);
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        var held = record(Property.STASIS, pos);
        var safe = record(Property.FIREPROOF, pos);
        try {
            helper.assertTrue(data.write(held) && data.write(safe) && !data.write(record(Property.STASIS, pos)),
                    "A cell must take one record of each property and no second one");
            data.remove(held.id());
            helper.assertTrue(!BlockOverwrites.stasis(level, pos, level.getBlockState(pos)) && BlockOverwrites.fireproof(level, pos),
                    "Lifting one record of a cell must leave its other record in force");
            level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            helper.assertTrue(!BlockOverwrites.fireproof(level, pos) && data.resolve(safe.id()) == null,
                    "The record must end with the block it was written on");
        } finally {
            data.remove(held.id());
            data.remove(safe.id());
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /** One round of what the game does to a block: it changes, grows, burns, falls on and is asked for its contents. */
    private static void touch(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.WHEAT.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.getBlockState(pos).randomTick(level, pos, level.getRandom());
        level.setBlock(pos, Blocks.BARREL.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN);
        BlockOverwrites.fireproof(level, pos);
        BlockOverwrites.unbreakable(level, pos);
        BlockOverwrites.noFall(level, pos, level.getBlockState(pos));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static Write record(Property property, BlockPos pos) {
        return new Write(UUID.randomUUID(), UUID.randomUUID(), TheWorldOverHeavenAddon.id("test"), property, 0,
                List.of(new Cell(new BlockPos(pos.getX(), pos.getY(), pos.getZ()), Blocks.STONE)), 0);
    }

    private static final class CountedPos extends BlockPos {
        private static final Set<Class<?>> RECORDS = Set.of(BlockOverwrites.class, BlockPropertyData.class);
        private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        private int reads;
        private int cells;

        private CountedPos(BlockPos pos) {
            super(pos.getX(), pos.getY(), pos.getZ());
        }

        private boolean asked() {
            return WALKER.walk(frames -> frames.limit(8).anyMatch(frame -> RECORDS.contains(frame.getDeclaringClass())));
        }

        @Override
        public int getX() {
            if (asked()) {
                reads++;
            }
            return super.getX();
        }

        @Override
        public int hashCode() {
            if (asked()) {
                reads++;
                cells++;
            }
            return super.hashCode();
        }

        @Override
        public long asLong() {
            if (asked()) {
                reads++;
                cells++;
            }
            return super.asLong();
        }
    }
}
