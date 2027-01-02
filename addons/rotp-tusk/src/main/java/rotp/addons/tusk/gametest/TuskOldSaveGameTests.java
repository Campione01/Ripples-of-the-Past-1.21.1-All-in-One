package rotp.addons.tusk.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskOpenSpaceLeaseData;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.history.WorldHistory;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings;

/**
 * Worlds and players saved while ACT4 still had Open Space, which the owner had taken out in R778. The names and keys
 * here are those the older versions wrote.
 */
@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskOldSaveGameTests {
    private static final String OPEN_SPACE = "tusk_open_space";
    private static final String LEASES_FILE = "rotp_t-open-space-leases";
    private static final int OPEN_TICKS = 200;
    private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** Around whom the recent past of the place is kept; null for nobody. */
    @Nullable private static UUID remembered;

    static {
        AreaHistory.remember(TuskAddon.id("gametest_old_save"),
                player -> player.getUUID().equals(remembered) ? new AreaMemory(8, 400) : null);
    }

    private TuskOldSaveGameTests() {}

    @GameTest(template = "empty", batch = "tusk_old_save_blocks", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void blocksAnOlderVersionHadTakenOutComeBack(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOldBlocks");
            ServerLevel level = fixture.level;
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            BlockPos behind = front.south();
            BlockPos last = behind.south();
            List<BlockPos> overdue = List.of(front, front.above(), behind);
            TuskAct4NailGameTests.onFinish(helper, () -> {
                level.removeBlockEntity(behind);
                for (BlockPos position : List.of(front.above(), front, behind, last, front.below())) {
                    level.setBlock(position, Blocks.AIR.defaultBlockState(), QUIETLY);
                }
            });
            BlockState door = Blocks.OAK_DOOR.defaultBlockState();
            level.setBlock(front.below(), Blocks.STONE.defaultBlockState(), QUIETLY);
            level.setBlock(front, door, QUIETLY);
            level.setBlock(front.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), QUIETLY);
            level.setBlock(behind, Blocks.BARREL.defaultBlockState(), QUIETLY);
            level.setBlock(last, Blocks.STONE.defaultBlockState(), QUIETLY);
            ((BarrelBlockEntity) level.getBlockEntity(behind)).setItem(0, new ItemStack(Items.DIAMOND));
            List<BlockState> before = overdue.stream().map(level::getBlockState).toList();

            long now = level.getGameTime();
            long lastDue = now + 30;
            ListTag leases = new ListTag();
            overdue.forEach(position -> leases.add(takenOut(level, position, now - 1000)));
            leases.add(takenOut(level, last, lastDue));
            helper.assertTrue(overdue.stream().allMatch(position -> level.getBlockState(position).isAir())
                    && level.getBlockState(last).isAir(), "Setup: the passage is not open");
            loadLeases(level, leases);

            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(!level.getBlockState(front).isAir(), "Waiting for the door to come back");
            }).thenExecute(() -> {
                List<BlockState> after = overdue.stream().map(level::getBlockState).toList();
                int diamonds = level.getBlockEntity(behind) instanceof BarrelBlockEntity barrel
                        ? barrel.countItem(Items.DIAMOND) : 0;
                var lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(front).inflate(6));
                helper.assertTrue(after.equals(before) && diamonds == 1 && lying.isEmpty(), "Instead of " + before
                        + " came back " + after + " with " + diamonds + " diamonds in the barrel, and there lie " + lying);
                helper.assertTrue(level.getBlockState(last).isAir(), "A block came back before its time");
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(last).is(Blocks.STONE), "Waiting for the last block to come back");
            }).thenExecute(() -> {
                helper.assertTrue(level.getGameTime() >= lastDue, "The last block came back before its time");
                helper.assertTrue(TuskOpenSpaceLeaseData.saved(level).activeCount() == 0,
                        "Blocks that are back are still held");
            }).thenSucceed();
        });
    }

    // Without its lease the gap that the rewind brings back would stay for good.
    @GameTest(template = "empty", batch = "tusk_old_save_rewound", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 200)
    public static void anOldPassageThatClosedSinceClosesAgainAfterARewind(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOldRewound");
            ServerLevel level = fixture.level;
            BlockPos front = BlockPos.containing(fixture.feet).offset(0, 1, 3);
            List<BlockPos> passage = List.of(front, front.south());
            AreaShape place = new AreaShape(front, 1, 1, 1);
            remembered = fixture.owner.getUUID();
            TuskAct4NailGameTests.onFinish(helper, () -> {
                remembered = null;
                passage.forEach(position -> level.setBlock(position, Blocks.AIR.defaultBlockState(), QUIETLY));
            });
            AreaWritten[] written = new AreaWritten[1];
            long[] rewoundAt = {-1L};
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(AreaHistory.rememberedTicks(level, place) > 0, "Waiting for the place to be remembered");
            }).thenExecute(() -> {
                ListTag leases = new ListTag();
                for (BlockPos position : passage) {
                    level.setBlock(position, Blocks.STONE.defaultBlockState(), QUIETLY);
                    leases.add(takenOut(level, position, level.getGameTime() + 60));
                }
                loadLeases(level, leases);
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).is(Blocks.STONE), "Waiting for the passage to close");
            }).thenIdle(10).thenExecute(() -> {
                rewoundAt[0] = level.getGameTime();
                MinecraftServer server = level.getServer();
                var label = new AreaLabel(UUID.randomUUID(), TuskAddon.id("gametest_old_save"), null, new CompoundTag());
                TuskAct4NailGameTests.onFinish(helper, () -> AreaHistory.forgetWrite(server, label.id()));
                helper.assertTrue(WorldHistory.runAtSafePoint(server, () ->
                                written[0] = AreaHistory.planMoment(level, place, 30, AreaRules.NONE).write(label)),
                        "The safe point must take the rewind");
            }).thenWaitUntil(() -> {
                helper.assertTrue(level.getBlockState(front).isAir(),
                        "Waiting for the rewind to bring the gap back: " + written[0]);
            }).thenExecute(() -> {
                int held = TuskOpenSpaceLeaseData.saved(level).activeCount();
                helper.assertTrue(held == 2, "The passage that is open again has " + held + " leases");
            }).thenWaitUntil(() -> {
                helper.assertTrue(passage.stream().allMatch(position -> level.getBlockState(position).is(Blocks.STONE)),
                        "Waiting for the passage to close again");
            }).thenExecute(() -> {
                long elapsed = level.getGameTime() - rewoundAt[0];
                helper.assertTrue(elapsed <= 60, "The passage closed " + elapsed + " ticks after the rewind");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_old_save_user", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aUserWhoHadOpenSpaceKeepsAllOtherMoves(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var source = TuskAct4NailGameTests.act4(helper, "TuskOldSource");
            List<String> bar = bar();
            List<String> offered = offered(source, bar);
            Set<Tag> skills = skills(source);
            CompoundTag save = source.owner.saveWithoutId(new CompoundTag());
            // Retain the second player's identity in the level.
            save.remove("UUID");
            CompoundTag progression = save.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                    .getCompound("jojo_ripples:stand_power").getCompound("powersData").getCompound("rotp_t:tusk");
            ListTag savedSkills = progression.getList("skills", Tag.TAG_STRING);
            helper.assertTrue(!offered.isEmpty() && !skills.isEmpty() && Set.copyOf(savedSkills).equals(skills),
                    "Setup: ACT4 offers " + offered + ", and of " + skills + " are saved " + savedSkills);
            savedSkills.add(StringTag.valueOf(OPEN_SPACE));
            progression.getCompound("ActionLearning").putFloat(OPEN_SPACE, 0.0F);

            var loaded = new TuskFixture(helper, "TuskOldUser");
            loaded.owner.load(save);
            loaded.positionOwner();
            helper.runAfterDelay(1, loaded::tickPlayer);
            helper.runAfterDelay(2, () -> {
                loaded.tickPlayer();
                loaded.summon();
                helper.assertTrue(TuskAddon.act(loaded.owner) == TuskAddon.ACT_4 && skills(loaded).equals(skills),
                        "Of ACT4 with " + skills + " came back act " + TuskAddon.act(loaded.owner) + " with " + skills(loaded));
                helper.assertTrue(offered(loaded, bar).equals(offered),
                        "ACT4 offered " + offered + ", and offers " + offered(loaded, bar) + " after the load");
                checkSavedBar(helper, bar, offered);
                helper.succeed();
            });
        });
    }

    private static void checkSavedBar(GameTestHelper helper, List<String> bar, List<String> offered) {
        String oldSettings = """
                {"groups":{"moveset_default_group":{"hotbars":[{"order":[
                "tusk_execution","tusk_open_space","tusk_select_act","tusk_nail_mode","tusk_advance","tusk_hole_mark",
                "tusk_mounted_assault","tusk_nail_scratch","tusk_hole_control","tusk_hole_recall"]}]}}}
                """;
        var saved = ControlSchemeSettings.fromJson(JsonParser.parseString(oldSettings).getAsJsonObject());
        List<String> savedOrder = saved.groups.get("moveset_default_group").hotbars.getFirst().order;
        List<String> order = ControlSchemeSettings.mergeOrder(bar, savedOrder);
        helper.assertTrue(order.equals(List.of("tusk_execution", "tusk_select_act", "tusk_nail_mode", "tusk_advance",
                        "tusk_hole_mark", "tusk_mounted_assault", "tusk_nail_scratch", "tusk_hole_control", "tusk_hole_recall")),
                "A saved bar must lose Open Space alone and keep its order: " + order);

        boolean[] selectable = new boolean[order.size()];
        for (int slot = 0; slot < selectable.length; slot++) {
            selectable[slot] = offered.contains(order.get(slot));
        }
        int chosen = HotbarSelectionRules.keepOnUsableSlot(savedOrder.indexOf(OPEN_SPACE), order.indexOf(OPEN_SPACE), selectable);
        helper.assertTrue(chosen >= 0 && chosen < order.size() && "tusk_select_act".equals(order.get(chosen)),
                "With Open Space chosen the choice must fall to the move in its place, not to slot " + chosen);
    }

    /** The moves of the bar as the moveset has them, each slot by its first. */
    private static List<String> bar() {
        return TuskAddon.TUSK.get().makeDefaultControlSchemeTemplate().defaultGroup.hotbars.getFirst().slots.stream()
                .map(slot -> slot.get(null).values().iterator().next()).toList();
    }

    private static List<String> offered(TuskFixture fixture, List<String> bar) {
        var moves = fixture.power().recomputeAvailableMoves();
        return bar.stream().filter(name -> moves.getContextVariationContainer(name) != null).toList();
    }

    private static Set<Tag> skills(TuskFixture fixture) {
        return Set.copyOf(fixture.power().getCurTypeData().serializeNBT(fixture.level.registryAccess())
                .getList("skills", Tag.TAG_STRING));
    }

    private static void loadLeases(ServerLevel level, ListTag leases) {
        CompoundTag file = new CompoundTag();
        file.put("Leases", leases);
        level.getDataStorage().set(LEASES_FILE, TuskOpenSpaceLeaseData.load(file, level.registryAccess()));
    }

    /** Takes the block out as Open Space did, and gives what the older version saved of it. */
    private static CompoundTag takenOut(ServerLevel level, BlockPos position, long dueAt) {
        BlockCopy copy = WorldCopies.takeBlock(level, position);
        CompoundTag lease = new CompoundTag();
        lease.putUUID("OwnerId", UUID.randomUUID());
        lease.putLong("Position", position.asLong());
        lease.putLong("CreatedAt", dueAt - OPEN_TICKS);
        lease.putLong("ExpiresAt", dueAt);
        lease.put("OriginalState", NbtUtils.writeBlockState(copy.state()));
        if (copy.data() != null) {
            lease.put("OriginalBlockEntity", copy.data().copy());
        }
        level.removeBlockEntity(position);
        level.setBlock(position, Blocks.AIR.defaultBlockState(), QUIETLY);
        return lease;
    }
}
