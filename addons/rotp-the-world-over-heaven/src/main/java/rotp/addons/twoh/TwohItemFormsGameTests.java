package rotp.addons.twoh;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.undo.WriteRun;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemFormsGameTests {
    private TwohItemFormsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_item_forms")
    public static void o20LockedBlockBecomesOneOrdinaryItemWithoutDrops(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            var chest = fixture.placeChest();
            chest.setItem(0, new ItemStack(Items.COAL, 8));
            var target = fixture.block();
            var plan = fixture.prepare(target, Items.STICK);
            helper.assertTrue(plan.item() == Items.STICK && plan.count() == 1, "A block did not quote a single item");

            var commit = plan.commit(fixture.player, target, fixture.run);
            helper.assertTrue(commit.code() == Code.OK && fixture.level.isEmptyBlock(fixture.pos),
                    "A valid chest did not convert to an item");
            fixture.assertOnlyOutput(commit, Items.STICK, 1);
            helper.assertTrue(commit.output().position().equals(fixture.center),
                    "The item did not appear at the centre of the removed block");
            helper.assertTrue(plan.commit(fixture.player, target, fixture.run).code() == Code.TARGET_LOST,
                    "A block form plan could commit twice");
            fixture.assertOnlyOutput(commit, Items.STICK, 1);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_forms")
    public static void o20DroppedStackUsesOutputLimitAndLosesSourceMetadata(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            var stack = new ItemStack(Items.DIRT, 40);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Old item name"));
            var source = fixture.spawn(stack);
            source.getPersistentData().putBoolean("rotp_twoh:death_drop", true);
            var target = drop(source);
            var plan = fixture.prepare(target, Items.ENDER_PEARL);
            int limit = Items.ENDER_PEARL.getDefaultInstance().getMaxStackSize();
            helper.assertTrue(plan.count() == limit, "The output quote did not clamp the source count");

            var commit = plan.commit(fixture.player, target, fixture.run);
            helper.assertTrue(commit.code() == Code.OK && source.isRemoved(),
                    "A valid item stack did not convert or left the old stack behind");
            fixture.assertOnlyOutput(commit, Items.ENDER_PEARL, limit);
            helper.assertTrue(!source.getUUID().equals(commit.output().getUUID())
                            && !commit.output().getPersistentData().contains("rotp_twoh:death_drop"),
                    "The result inherited the source UUID or revive stamp");
            helper.assertTrue(plan.commit(fixture.player, target, fixture.run).code() == Code.TARGET_LOST,
                    "An item form plan could commit twice");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_forms")
    public static void o20BreakAndSpawnVetoesKeepBothSources(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            var chest = fixture.placeChest();
            chest.setItem(0, new ItemStack(Items.COAL, 8));
            var block = fixture.block();
            Consumer<BlockEvent.BreakEvent> vetoBreak = event -> {
                if (event.getPlayer() == fixture.player && event.getPos().equals(fixture.pos)) {
                    helper.assertTrue(EraseProbe.isProbing(), "FORM submitted a real break instead of a permission probe");
                    event.setCanceled(true);
                }
            };
            var oldProbe = TwohConfig.value(TwohConfig.ERASE_PROTECTION_PROBE);
            TwohConfig.ERASE_PROTECTION_PROBE.set(EraseProbe.Mode.BREAK_EVENT);
            NeoForge.EVENT_BUS.addListener(vetoBreak);
            try {
                helper.assertTrue(fixture.prepare(block, Items.STICK).commit(fixture.player, block, fixture.run).code() == Code.NO_PERMISSION
                                && chest.getItem(0).getCount() == 8 && fixture.items().isEmpty(),
                        "A break veto consumed the block, its cargo, or produced an item");
            } finally {
                NeoForge.EVENT_BUS.unregister(vetoBreak);
                TwohConfig.ERASE_PROTECTION_PROBE.set(oldProbe);
            }

            var source = fixture.spawn(new ItemStack(Items.DIRT, 9));
            Consumer<EntityJoinLevelEvent> vetoSpawn = event -> {
                if (fixture.isOutputJoin(event)) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(vetoSpawn);
            try {
                var fromBlock = fixture.prepare(block, Items.STICK).commit(fixture.player, block, fixture.run);
                var fromItem = fixture.prepare(drop(source), Items.STICK).commit(fixture.player, drop(source), fixture.run);
                helper.assertTrue(fromBlock.code() == Code.PROTECTED && fromItem.code() == Code.PROTECTED
                                && fixture.level.getBlockEntity(fixture.pos) == chest && chest.getItem(0).getCount() == 8
                                && source.isAlive() && source.getItem().is(Items.DIRT) && source.getItem().getCount() == 9
                                && fixture.items().equals(List.of(source)),
                        "An item join veto consumed a source or left an extra item");
            } finally {
                NeoForge.EVENT_BUS.unregister(vetoSpawn);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_item_forms")
    public static void a49ItemFormsRefuseProtectedInputOutputAndLateBlockCargo(GameTestHelper helper) {
        try (var fixture = new Fixture(helper)) {
            StandProofGameTests.withProtectedItem(item -> {
                TwohOwnedItems.add(fixture.player, item);
                var protectedDrop = fixture.spawn(new ItemStack(item));
                var protectedTarget = drop(protectedDrop);
                var protectedInput = TwohItemForms.prepare(fixture.player, protectedTarget, Items.STICK);
                helper.assertTrue(protectedInput.code() == Code.SPECIAL && protectedInput.plan() == null
                                && protectedDrop.isAlive() && protectedDrop.getItem().is(item),
                        "A49 admitted a protected source item");

                var chest = fixture.placeChest();
                var block = fixture.block();
                var protectedOutput = TwohItemForms.prepare(fixture.player, block, item);
                helper.assertTrue(protectedOutput.code() == Code.SPECIAL && protectedOutput.plan() == null
                                && protectedOutput.itemRefusal() == ItemCreation.Refusal.SPECIAL,
                        "A49 admitted a protected result item");
                chest.setItem(0, new ItemStack(item));
                var protectedCargo = TwohItemForms.prepare(fixture.player, block, Items.STICK);
                helper.assertTrue(protectedCargo.code() == Code.SPECIAL && protectedCargo.plan() == null,
                        "A49 admitted a block with protected cargo");
                chest.setItem(0, ItemStack.EMPTY);

                var plan = fixture.prepare(block, Items.STICK);
                Consumer<EntityJoinLevelEvent> insertCargo = event -> {
                    if (fixture.isOutputJoin(event)) {
                        chest.setItem(0, new ItemStack(item));
                    }
                };
                NeoForge.EVENT_BUS.addListener(insertCargo);
                try {
                    var commit = plan.commit(fixture.player, block, fixture.run);
                    helper.assertTrue(commit.code() == Code.SPECIAL && commit.output() == null
                                    && fixture.level.getBlockEntity(fixture.pos) == chest && chest.getItem(0).is(item)
                                    && fixture.items().equals(List.of(protectedDrop)),
                            "A49 did not roll back the provisional output when a join hook added protected cargo");
                } finally {
                    NeoForge.EVENT_BUS.unregister(insertCargo);
                }
            });
        }
        helper.succeed();
    }

    private static Resolution drop(ItemEntity entity) {
        return new Resolution(Code.OK, 0, null, null, entity);
    }

    private static final class Fixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final TwohMockPlayer player;
        private final WriteRun run;
        private final ServerLevel level;
        private final BlockPos pos;
        private final Vec3 center;
        private final BlockState old;

        private Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            player = new TwohMockPlayer(helper);
            run = new WriteRun(player, TheWorldOverHeavenAddon.id("form"), null);
            pos = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            center = Vec3.atCenterOf(pos);
            old = level.getBlockState(pos);
            TwohOwnedItems.add(player, Items.STICK);
            TwohOwnedItems.add(player, Items.ENDER_PEARL);
        }

        private ChestBlockEntity placeChest() {
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            return (ChestBlockEntity) Objects.requireNonNull(level.getBlockEntity(pos));
        }

        private Resolution block() {
            return new Resolution(Code.OK, 0, pos, level.getBlockState(pos), null);
        }

        private ItemEntity spawn(ItemStack stack) {
            var item = new ItemEntity(level, center.x, center.y, center.z, stack);
            helper.assertTrue(level.addFreshEntity(item), "Could not spawn the source stack");
            return item;
        }

        private List<ItemEntity> items() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1), ItemEntity::isAlive);
        }

        private TwohItemForms.Plan prepare(Resolution target, Item result) {
            var check = TwohItemForms.prepare(player, target, result);
            helper.assertTrue(check.code() == Code.OK && check.plan() != null, "FORM could not prepare: " + check);
            return check.plan();
        }

        private void assertOnlyOutput(TwohItemForms.Commit commit, Item item, int count) {
            var output = commit.output();
            helper.assertTrue(output != null && items().equals(List.of(output))
                            && output.getItem().is(item) && output.getItem().getCount() == count
                            && output.getItem().getComponentsPatch().isEmpty(),
                    "FORM produced an extra drop, incorrect count, or inherited components");
        }

        private boolean isOutputJoin(EntityJoinLevelEvent event) {
            return event.getLevel() == level && event.getEntity() instanceof ItemEntity item
                    && item.getItem().is(Items.STICK) && center.equals(item.position());
        }

        @Override
        public void close() {
            rotp.core.api.history.SilentBlocks.set(level, pos, old);
            items().forEach(ItemEntity::discard);
        }
    }
}
