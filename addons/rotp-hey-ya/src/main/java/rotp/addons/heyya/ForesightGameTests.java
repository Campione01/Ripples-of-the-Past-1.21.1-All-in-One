package rotp.addons.heyya;

import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ForesightGameTests {
    private ForesightGameTests() {}

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID,
            batch = "hey_ya_treasure", timeoutTicks = 140)
    public static void foresightSelectsRareOreForSixSeconds(GameTestHelper helper) {
        ServerPlayer user = HeyYaGameTests.summon(helper);
        BlockPos diamond = new BlockPos(5, 2, 2);
        // The server keeps earlier batches in the same grid. Do not leave targets for another scan.
        Runnable cleanup = () -> {
            HeyYaGameTests.remove(user);
            helper.setBlock(7, 2, 7, Blocks.AIR);
            helper.setBlock(2, 2, 3, Blocks.AIR);
            helper.setBlock(3, 2, 2, Blocks.AIR);
            helper.setBlock(diamond, Blocks.AIR);
        };
        try {
            helper.setBlock(7, 2, 7, Blocks.GOLD_ORE);
            helper.assertTrue(!Foresight.nearTreasure(user), "The passive searched beyond six blocks");
            helper.setBlock(2, 2, 3, Blocks.IRON_ORE);
            helper.setBlock(3, 2, 2, Blocks.CHEST);
            helper.assertTrue(!Foresight.nearTreasure(user), "The passive took ordinary ore or an opened chest for treasure");
            helper.setBlock(diamond, Blocks.DEEPSLATE_DIAMOND_ORE);
            helper.assertTrue(Foresight.nearTreasure(user), "The passive missed a rare ore");
            HeyYaGameTests.press(user, HeyYaMod.FORESIGHT.get());
            ForesightPayload mark = ForesightPayload.current(user);
            helper.assertTrue(mark != null && mark.block().filter(helper.absolutePos(diamond)::equals).isPresent()
                    && mark.contact().isEmpty() && mark.owner().equals(user.getUUID())
                    && mark.pingAt() == helper.getLevel().getGameTime(),
                    "Foresight did not mark the nearest rare ore over iron and an ordinary chest");
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
        boolean[] stillMarked = new boolean[1];
        helper.runAfterDelay(119, () -> stillMarked[0] = ForesightPayload.current(user) != null);
        helper.runAfterDelay(120, () -> {
            try {
                helper.assertTrue(stillMarked[0], "The private mark disappeared before tick 120");
                helper.assertTrue(ForesightPayload.current(user) == null, "The private mark outlived tick 120");
            } finally {
                cleanup.run();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID,
            batch = "hey_ya_told", timeoutTicks = 80)
    public static void thePassiveTellsOfAPlaceOnce(GameTestHelper helper) {
        BlockPos vein = new BlockPos(6, 2, 2);
        BlockPos chestPos = new BlockPos(2, 2, 7);
        // a whisper keeps two seconds from the last cue, which is the level's first tick here
        helper.runAfterDelay(45, () -> {
            ServerPlayer user = HeyYaGameTests.summon(helper);
            try {
                helper.setBlock(vein, Blocks.DIAMOND_ORE);
                helper.setBlock(vein.above(), Blocks.DIAMOND_ORE);
                HeyYaAbility.whisper(user);
                var first = AdviceState.current(user, AdviceState.WHISPER);
                helper.assertTrue(first.getString("Key").equals("treasure"), "The passive did not tell of the diamonds");
                helper.setBlock(vein, Blocks.AIR);
                HeyYaAbility.whisper(user);
                helper.assertTrue(first.equals(AdviceState.current(user, AdviceState.WHISPER)),
                        "The rest of the same vein was told of again");
                helper.setBlock(chestPos, Blocks.CHEST);
                ChestBlockEntity chest = helper.getBlockEntity(chestPos);
                chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
                HeyYaAbility.whisper(user);
                var second = AdviceState.current(user, AdviceState.WHISPER);
                chest.setLootTable(null);
                helper.assertTrue(second.getString("Key").equals("treasure") && !second.equals(first),
                        "A told vein kept the passive from telling of an unopened chest 5 blocks away");
            } finally {
                HeyYaGameTests.remove(user);
                helper.setBlock(vein, Blocks.AIR);
                helper.setBlock(vein.above(), Blocks.AIR);
                helper.setBlock(chestPos, Blocks.AIR);
            }
            helper.succeed();
        });
    }

    // The passive's 6 and the hint's 24 blocks are those of a user of size 1; the body size scales them.
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID,
            batch = "hey_ya_size", timeoutTicks = 40)
    public static void foresightReachesByTheUsersBodySize(GameTestHelper helper) {
        ServerPlayer user = HeyYaGameTests.summon(helper);
        try {
            for (double size : new double[] {0.5, 1, 2}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = ore(helper, 5, () -> Foresight.nearTreasure(user));
                boolean far = ore(helper, 7, () -> Foresight.nearTreasure(user));
                helper.assertTrue(near == (size >= 1) && far == (size > 1), "At size " + size
                        + " the passive found an ore 5 blocks up: " + near + ", 7 blocks up: " + far);
                near = ore(helper, 21, () -> Foresight.select(user).block() != null);
                far = ore(helper, 30, () -> Foresight.select(user).block() != null);
                helper.assertTrue(near == (size >= 1) && far == (size > 1), "At size " + size
                        + " Foresight found an ore 21 blocks up: " + near + ", 30 blocks up: " + far);
            }
        } finally {
            HeyYaGameTests.remove(user);
        }
        helper.succeed();
    }

    private static boolean ore(GameTestHelper helper, int up, BooleanSupplier found) {
        helper.setBlock(2, 2 + up, 2, Blocks.DIAMOND_ORE);
        try {
            return found.getAsBoolean();
        } finally {
            helper.setBlock(2, 2 + up, 2, Blocks.AIR);
        }
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID,
            batch = "hey_ya_treasure", timeoutTicks = 40)
    public static void foresightPreservesUnopenedChestLoot(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            BlockPos chestPos = new BlockPos(2, 2, 4);
            helper.setBlock(chestPos, Blocks.CHEST);
            ChestBlockEntity chest = helper.getBlockEntity(chestPos);
            chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
            helper.setBlock(6, 2, 2, Blocks.ANCIENT_DEBRIS);
            ServerPlayer user = HeyYaGameTests.summon(helper);
            try {
                HeyYaGameTests.press(user, HeyYaMod.FORESIGHT.get());
                ForesightPayload mark = ForesightPayload.current(user);
                helper.assertTrue(mark != null && mark.block().filter(helper.absolutePos(chestPos)::equals).isPresent(),
                        "Foresight missed the nearer unopened loot chest");
                helper.assertTrue(chest.getLootTable() == BuiltInLootTables.SIMPLE_DUNGEON, "Foresight rolled chest loot");
                HeyYaMod.HEY_YA.get().forceUnsummon(user, StandPower.get(user));
                helper.assertTrue(ForesightPayload.current(user) == null, "Recall left the private mark visible");
            } finally {
                chest.setLootTable(null);
                HeyYaGameTests.remove(user);
                helper.setBlock(chestPos, Blocks.AIR);
                helper.setBlock(6, 2, 2, Blocks.AIR);
            }
            helper.succeed();
        });
    }

    // No neighboring treasure fixtures should fall within the 24-block ambush search.
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID,
            batch = "hey_ya_ambush", timeoutTicks = 40)
    public static void foresightWarnsOfNearestHiddenHostile(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            for (int y = 2; y <= 4; y++) {
                for (int z = 1; z <= 5; z++) helper.setBlock(4, y, z, Blocks.STONE);
            }
            Creeper visible = helper.spawnWithNoFreeWill(EntityType.CREEPER, 2, 2, 4);
            Creeper hidden = helper.spawnWithNoFreeWill(EntityType.CREEPER, 6, 2, 2);
            Creeper farther = helper.spawnWithNoFreeWill(EntityType.CREEPER, 6, 2, 5);
            ServerPlayer user = HeyYaGameTests.summon(helper);
            try {
                helper.assertTrue(user.hasLineOfSight(visible) && !user.hasLineOfSight(hidden)
                        && !user.hasLineOfSight(farther), "Invalid ambush sight lines");
                HeyYaGameTests.press(user, HeyYaMod.FORESIGHT.get());
                ForesightPayload mark = ForesightPayload.current(user);
                helper.assertTrue(mark != null && mark.contact().filter(target -> target.id() == hidden.getId()
                        && target.uuid().equals(hidden.getUUID())).isPresent(),
                        "Foresight did not select the nearest concealed enemy");
                helper.assertTrue(!hidden.isCurrentlyGlowing(), "Foresight exposed its target to other players");
            } finally {
                HeyYaGameTests.remove(user);
                visible.discard();
                hidden.discard();
                farther.discard();
            }
            helper.succeed();
        });
    }
}
