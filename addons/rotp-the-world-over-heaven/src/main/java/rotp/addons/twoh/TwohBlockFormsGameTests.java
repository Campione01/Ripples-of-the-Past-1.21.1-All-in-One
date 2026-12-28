package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.api.history.SilentBlocks;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockFormsGameTests {
    private TwohBlockFormsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void blockFormsSkipLandProbesByDefault(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            var level = fixture.level;
            var pos = fixture.pos;
            int[] probes = {0};
            Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(pos)) {
                    probes[0]++;
                    event.setCanceled(true);
                }
            };
            Consumer<LivingDestroyBlockEvent> air = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(pos) && event.getState().isAir()) {
                    probes[0]++;
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(veto);
            NeoForge.EVENT_BUS.addListener(air);
            try {
                level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
                var source = fixture.target();
                var block = fixture.prepare(Blocks.STONE, false);
                helper.assertTrue(block.probe(fixture.player, source) == Code.OK
                                && block.commit(fixture.player, source, fixture.run) == Code.OK && level.getBlockState(pos).is(Blocks.STONE),
                        "A block form must ignore simulated placements at charge and commit by default");

                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                var vacant = fixture.target();
                var front = fixture.prepare(Blocks.STONE, true);
                helper.assertTrue(front.probe(fixture.player, vacant) == Code.OK
                                && front.commit(fixture.player, vacant, fixture.run) == Code.OK && level.getBlockState(pos).is(Blocks.STONE),
                        "A front form must write the vacant cell without a land probe");

                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                var drop = fixture.drop(new ItemStack(Items.COAL, 3));
                var target = fixture.target(drop);
                var stale = fixture.prepareDrop(target);
                var replacement = drop.getItem().copy();
                drop.setItem(replacement);
                helper.assertTrue(stale.commit(fixture.player, target, fixture.run) == Code.TARGET_LOST
                                && level.getBlockState(pos).isAir() && drop.getItem() == replacement && replacement.getCount() == 3,
                        "A replaced stack must invalidate the plan even without placement callbacks");
                var plan = fixture.prepareDrop(target);
                helper.assertTrue(plan.probe(fixture.player, target) == Code.OK && plan.commit(fixture.player, target, fixture.run) == Code.OK
                                && level.getBlockState(pos).is(Blocks.STONE) && drop.getItem().getCount() == 2 && probes[0] == 0,
                        "A dropped-item form must consume one unit without probing a simulated placement or air break");
            } finally {
                NeoForge.EVENT_BUS.unregister(air);
                NeoForge.EVENT_BUS.unregister(veto);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void o20BlockFormReportsProspectivePlacementAndKeepsVetoedSource(GameTestHelper helper) {
        var previous = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        try (var fixture = new Fixture(helper)) {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            var level = fixture.level;
            var pos = fixture.pos;
            var original = Blocks.CHEST.defaultBlockState();
            var result = Blocks.STONE.defaultBlockState();
            level.setBlockAndUpdate(pos, original);
            var chest = (ChestBlockEntity) level.getBlockEntity(pos);
            chest.setItem(0, new ItemStack(Items.COAL, 8));
            var snapshots = new ArrayList<BlockSnapshot>();
            Consumer<BlockEvent.EntityPlaceEvent> placement = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(pos)) {
                    var snapshot = event.getBlockSnapshot();
                    helper.assertTrue(event.getClass() == BlockEvent.EntityPlaceEvent.class
                                    && event.getLevel() == level && snapshot.getState() == original
                                    && snapshot.getCurrentState() == result && event.getPlacedBlock() == result
                                    && event.getState() == result,
                            "The standard placement event must expose the old snapshot and the proposed result");
                    helper.assertTrue(level.getBlockState(pos) == original && level.getBlockEntity(pos) == chest
                                    && chest.getItem(0).getCount() == 8
                                    && BlockSnapshot.create(level.dimension(), level, pos).getCurrentState() == original,
                            "The placement probe must leave the real block, inventory and unrelated snapshots unchanged");
                    snapshots.add(snapshot);
                    if (snapshots.size() == 1) {
                        event.setCanceled(true);
                    }
                }
            };
            NeoForge.EVENT_BUS.addListener(placement);
            try {
                var first = fixture.prepare(Blocks.STONE, false);
                helper.assertTrue(first.commit(fixture.player, fixture.target(), fixture.run) == Code.NO_PERMISSION
                                && snapshots.size() == 1 && level.getBlockEntity(pos) == chest
                                && chest.getItem(0).getCount() == 8 && fixture.newDrops().isEmpty(),
                        "The result-sensitive place veto must leave the original block and inventory untouched");
                helper.assertTrue(snapshots.getFirst().getCurrentState() == original,
                        "The prospective state must expire when the event returns");

                var second = fixture.prepare(Blocks.STONE, false);
                helper.assertTrue(second.output() == Blocks.STONE && second.item() == Items.STONE
                                && second.position().equals(pos), "The block quote exposed the wrong cell or block item");
                helper.assertTrue(second.commit(fixture.player, fixture.target(), fixture.run) == Code.OK && snapshots.size() == 2
                                && level.getBlockState(pos) == result && level.getBlockEntity(pos) == null
                                && fixture.newDrops().isEmpty(),
                        "An allowed block form must commit its default state without carrying or dropping source items");
                helper.assertTrue(second.commit(fixture.player, fixture.target(), fixture.run) == Code.TARGET_LOST,
                        "A block-form quote must commit at most once");
            } finally {
                NeoForge.EVENT_BUS.unregister(placement);
            }
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void o20BlockFormRechecksProtectedCargoAndStaleFrontCells(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            var level = fixture.level;
            var pos = fixture.pos;
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            var chest = (ChestBlockEntity) level.getBlockEntity(pos);
            StandProofGameTests.withProtectedItem(item -> {
                var beforeCommit = fixture.prepare(Blocks.STONE, false);
                chest.setItem(0, new ItemStack(item));
                helper.assertTrue(beforeCommit.commit(fixture.player, fixture.target(), fixture.run) == Code.SPECIAL
                                && level.getBlockEntity(pos) == chest && chest.getItem(0).is(item),
                        "The block form must recheck protected cargo at commit without a placement callback");
                chest.setItem(0, ItemStack.EMPTY);
                Consumer<BlockEvent.EntityPlaceEvent> protectLateCargo = event -> {
                    if (event.getEntity() == fixture.player && event.getPos().equals(pos)) {
                        chest.setItem(0, new ItemStack(item));
                    }
                };
                var plan = fixture.prepare(Blocks.STONE, false);
                var previousLand = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
                NeoForge.EVENT_BUS.addListener(protectLateCargo);
                try {
                    TwohConfig.RESPECT_LAND_PROTECTION.set(true);
                    helper.assertTrue(plan.commit(fixture.player, fixture.target(), fixture.run) == Code.SPECIAL
                                    && level.getBlockEntity(pos) == chest && chest.getItem(0).is(item),
                            "The block form must recheck protection after a placement callback adds protected cargo");
                } finally {
                    TwohConfig.RESPECT_LAND_PROTECTION.set(previousLand);
                    NeoForge.EVENT_BUS.unregister(protectLateCargo);
                    chest.setItem(0, ItemStack.EMPTY);
                }
            });

            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            var vacant = fixture.target();
            var stale = fixture.prepare(Blocks.STONE, true);
            level.setBlockAndUpdate(pos, Blocks.OAK_LOG.defaultBlockState());
            helper.assertTrue(stale.commit(fixture.player, vacant, fixture.run) == Code.TARGET_LOST && level.getBlockState(pos).is(Blocks.OAK_LOG),
                    "A front form must refuse a cell filled after preparing, even with a stale resolution");

            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            int[] breaks = {0};
            Consumer<BlockEvent.BreakEvent> recordBreak = event -> {
                if (event.getPlayer() == fixture.player && event.getPos().equals(pos)) {
                    breaks[0]++;
                }
            };
            var previous = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
            TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.BREAK_EVENT);
            NeoForge.EVENT_BUS.addListener(recordBreak);
            try {
                var front = fixture.prepare(Blocks.STONE, true);
                helper.assertTrue(front.commit(fixture.player, fixture.target(), fixture.run) == Code.OK && breaks[0] == 0
                                && level.getBlockState(pos).is(Blocks.STONE) && fixture.newDrops().isEmpty(),
                        "A vacant front cell must accept the result through placement without a synthetic air break");
            } finally {
                NeoForge.EVENT_BUS.unregister(recordBreak);
                TwohConfig.ERASE_PROTECTION_PROBE.set(previous);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void o20DroppedItemBlockFormConsumesOnlyOneAndCommitsOnce(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.AIR.defaultBlockState());
            var stack = new ItemStack(Items.COAL, 3);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Form source"));
            var expected = stack.copyWithCount(2);
            var drop = fixture.drop(stack);
            var target = fixture.target(drop);
            var plan = fixture.prepareDrop(target);

            helper.assertTrue(plan.position().equals(drop.blockPosition())
                            && plan.probe(fixture.player, target) == Code.OK
                            && fixture.level.getBlockState(fixture.pos).isAir() && drop.getItem() == stack
                            && stack.getCount() == 3,
                    "A placement probe must leave the locked stack and destination in place");
            helper.assertTrue(plan.commit(fixture.player, target, fixture.run) == Code.OK
                            && fixture.level.getBlockState(fixture.pos) == Blocks.STONE.defaultBlockState()
                            && fixture.level.getEntity(drop.getUUID()) == drop && ItemStack.matches(expected, drop.getItem())
                            && fixture.newDrops().equals(List.of(drop)),
                    "A successful dropped-item form must consume one unit and retain the rest in the same entity");
            // Restore both inputs to exercise the one-shot guard independently of the stale destination and stack.
            stack.setCount(3);
            drop.setItem(stack);
            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.AIR.defaultBlockState());
            helper.assertTrue(plan.commit(fixture.player, target, fixture.run) == Code.TARGET_LOST
                            && drop.getItem() == stack && stack.getCount() == 3
                            && fixture.level.getBlockState(fixture.pos).isAir(),
                    "A repeated commit must not consume another unit even if the original inputs are restored");

            drop.discard();
            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.WATER.defaultBlockState());
            var last = fixture.drop(new ItemStack(Items.COAL));
            var lastTarget = fixture.target(last);
            helper.assertTrue(fixture.prepareDrop(lastTarget).commit(fixture.player, lastTarget, fixture.run) == Code.OK
                            && last.isRemoved() && fixture.level.getBlockState(fixture.pos).is(Blocks.STONE)
                            && fixture.newDrops().isEmpty(),
                    "Replacing a replaceable fluid with the last unit must remove the exhausted item entity");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void o20DroppedItemBlockFormKeepsStandProofAndPlacementVetoSources(GameTestHelper helper) {
        var previous = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        try (var fixture = new Fixture(helper)) {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.AIR.defaultBlockState());
            StandProofGameTests.withProtectedItem(item -> {
                var stack = new ItemStack(item, 3);
                var drop = fixture.drop(stack);
                var preparation = TwohBlockForms.prepare(fixture.player, fixture.target(drop), Blocks.STONE, false);
                helper.assertTrue(preparation.code() == Code.SPECIAL && preparation.plan() == null
                                && fixture.level.getEntity(drop.getUUID()) == drop && drop.getItem() == stack
                                && stack.getCount() == 3 && drop.blockPosition().equals(fixture.pos)
                                && fixture.level.getBlockState(fixture.pos).isAir(),
                        "StandProof must leave the dropped material and position untouched");
                drop.discard();
            });

            var stack = new ItemStack(Items.COAL, 3);
            var drop = fixture.drop(stack);
            var target = fixture.target(drop);
            var plan = fixture.prepareDrop(target);
            int[] calls = {0};
            Consumer<BlockEvent.EntityPlaceEvent> veto = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(fixture.pos)) {
                    calls[0]++;
                    helper.assertTrue(fixture.level.getBlockState(fixture.pos).isAir()
                                    && drop.getItem() == stack && stack.getCount() == 3
                                    && event.getPlacedBlock() == Blocks.STONE.defaultBlockState(),
                            "The place probe must show the prospective block before consuming the item");
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(veto);
            try {
                helper.assertTrue(plan.commit(fixture.player, target, fixture.run) == Code.NO_PERMISSION && calls[0] == 1
                                && fixture.level.getBlockState(fixture.pos).isAir()
                                && fixture.level.getEntity(drop.getUUID()) == drop && drop.getItem() == stack
                                && stack.getCount() == 3 && drop.blockPosition().equals(fixture.pos),
                        "A placement veto must change neither the dropped stack nor the destination");
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
            }
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_block_forms")
    public static void o20DroppedItemBlockFormRechecksDestinationAndStackAfterPlaceProbe(GameTestHelper helper) {
        var previous = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        try (var fixture = new Fixture(helper)) {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            var above = fixture.pos.above();
            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.OAK_LOG.defaultBlockState());
            fixture.level.setBlockAndUpdate(above, Blocks.OAK_LOG.defaultBlockState());
            var drop = fixture.drop(new ItemStack(Items.COAL, 3));
            var target = fixture.target(drop);
            var occupied = TwohBlockForms.prepare(fixture.player, target, Blocks.STONE, false);
            boolean kept = fixture.level.getBlockState(fixture.pos).is(Blocks.OAK_LOG) && fixture.level.getBlockState(above).is(Blocks.OAK_LOG);
            fixture.level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
            helper.assertTrue(occupied.code() == Code.POSITION_UNSAFE && occupied.plan() == null && kept && drop.getItem().getCount() == 3,
                    "A drop with a block in its cell and in the one above must stay as it is, but was told " + occupied.code());

            fixture.level.setBlockAndUpdate(fixture.pos, Blocks.AIR.defaultBlockState());
            var plan = fixture.prepareDrop(target);
            var original = drop.getItem();
            var equivalent = original.copy();
            Consumer<BlockEvent.EntityPlaceEvent> replaceDrop = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(fixture.pos)) {
                    drop.setItem(equivalent);
                }
            };
            NeoForge.EVENT_BUS.addListener(replaceDrop);
            try {
                helper.assertTrue(plan.commit(fixture.player, target, fixture.run) == Code.TARGET_LOST
                                && fixture.level.getBlockState(fixture.pos).isAir() && drop.getItem() == equivalent
                                && original.getCount() == 3 && equivalent.getCount() == 3,
                        "An equal replacement stack must remain untouched if installed by a placement listener");
            } finally {
                NeoForge.EVENT_BUS.unregister(replaceDrop);
            }

            var staleCell = fixture.prepareDrop(target);
            Consumer<BlockEvent.EntityPlaceEvent> occupy = event -> {
                if (event.getEntity() == fixture.player && event.getPos().equals(fixture.pos)) {
                    fixture.level.setBlockAndUpdate(fixture.pos, Blocks.OAK_LOG.defaultBlockState());
                }
            };
            NeoForge.EVENT_BUS.addListener(occupy);
            try {
                helper.assertTrue(staleCell.commit(fixture.player, target, fixture.run) == Code.TARGET_LOST
                                && fixture.level.getBlockState(fixture.pos).is(Blocks.OAK_LOG)
                                && drop.getItem() == equivalent && equivalent.getCount() == 3,
                        "A cell filled by a placement listener must retain its new block and the untouched stack");
            } finally {
                NeoForge.EVENT_BUS.unregister(occupy);
            }
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(previous);
        }
        helper.succeed();
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final TwohMockPlayer player;
        private final BlockPos pos;
        private final WriteRun run;
        private final BlockState initialState;
        private final @Nullable CompoundTag initialBlockEntity;
        private final List<ItemEntity> initialDrops;

        private Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            player = new TwohMockPlayer(helper);
            run = new WriteRun(player, TheWorldOverHeavenAddon.id("form"), KindNames.of(Blocks.STONE));
            pos = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            initialState = level.getBlockState(pos);
            var blockEntity = level.getBlockEntity(pos);
            initialBlockEntity = blockEntity == null ? null : blockEntity.saveWithFullMetadata(level.registryAccess());
            initialDrops = drops();
            TwohOwnedItems.add(player, Items.STONE);
        }

        private Resolution target() {
            return new Resolution(Code.OK, 0, pos, level.getBlockState(pos), null);
        }

        private Resolution target(ItemEntity drop) {
            return new Resolution(Code.OK, 0, null, null, drop);
        }

        private ItemEntity drop(ItemStack stack) {
            var drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
            helper.assertTrue(level.addFreshEntity(drop), "Could not load the form source drop");
            return drop;
        }

        private TwohBlockForms.Plan prepareDrop(Resolution target) {
            var prepared = TwohBlockForms.prepare(player, target, Blocks.STONE, false);
            helper.assertTrue(prepared.code() == Code.OK && prepared.plan() != null,
                    "Could not prepare a dropped-item block form: " + prepared.code());
            return prepared.plan();
        }

        private TwohBlockForms.Plan prepare(Block result, boolean front) {
            var prepared = TwohBlockForms.prepare(player, target(), result, front);
            helper.assertTrue(prepared.code() == Code.OK && prepared.plan() != null,
                    "Could not prepare a block form: " + prepared.code());
            return prepared.plan();
        }

        private List<ItemEntity> drops() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), ItemEntity::isAlive);
        }

        private List<ItemEntity> newDrops() {
            return drops().stream().filter(drop -> !initialDrops.contains(drop)).toList();
        }

        @Override
        public void close() {
            newDrops().forEach(ItemEntity::discard);
            WriteLog.forget(level.getServer(), write -> write.author().equals(player.getUUID()));
            SilentBlocks.set(level, pos, initialState);
            if (initialBlockEntity != null) {
                SilentBlocks.loadBlockEntity(level, pos, initialBlockEntity);
            }
        }
    }
}
