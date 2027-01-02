package rotp.addons.gratefuldead.gametest;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.state.BlockAgingData;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WitheredLeafRestoreGameTests {
    private static final short KEY = 1;

    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = "rotpGdLeafRestore", timeoutTicks = 60)
    public static void restoringAWitheredLeafTakesItsSapling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.getGameTime() % BlockAgingData.TREE_WITHER_INTERVAL_TICKS == 0,
                        "Waiting for a tree withering tick"))
                .thenExecute(() -> witherAndRestore(helper, level));
    }

    private static void witherAndRestore(GameTestHelper helper, ServerLevel level) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos leaf = new ChunkPos(origin).getBlockAt(8, origin.getY() + 31, 10);
        var before = level.getBlockState(leaf);
        AABB area = new AABB(leaf).inflate(4);
        var owner = BlockAgingLoadGameTests.owner(helper);
        Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
        Runnable close = () -> {
            AbilityInput.keyRelease(KEY, user);
            GameTestPlayers.discardAfterFailedSetup(user);
            level.getServer().getPlayerList().remove(owner);
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(Entity::discard);
            CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(leaf));
            level.setBlockAndUpdate(leaf, before);
        };
        try {
            owner.setNoGravity(true);
            owner.moveTo(leaf.getX() + 0.5, leaf.getY() + 3, leaf.getZ() + 0.5);
            owner.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standBreaksBlocks = true;
            user.setNoGravity(true);
            user.moveTo(leaf.getX() + 0.5, leaf.getY() - 1, leaf.getZ() - 1.5, 0, 0);
            helper.assertTrue(level.addFreshEntity(user), "Could not add the restorer");
            var power = PowerClass.STAND.attachGet(user);
            var diamond = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("crazy_diamond"));
            power.setStand(diamond);
            power.skipProgression();
            helper.assertTrue(diamond.summon(user, power), "Could not summon Crazy Diamond");
            var stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            power.setStamina(power.getMaxStamina());
            level.setBlockAndUpdate(leaf, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            BlockAgingData data = new BlockAgingData();
            helper.assertTrue(data.age(level, leaf, owner.getUUID(), 0, 1), "The leaf did not age");
            withSaplingDrop(level, data);
            helper.assertTrue(level.isEmptyBlock(leaf) && ground(level, area) == 1
                    && user.getInventory().countItem(Items.OAK_SAPLING) == 0, "The withered leaf must drop one sapling");
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area)) {
                item.setNoGravity(true);
                item.setDeltaMovement(Vec3.ZERO);
            }
            var move = power.recomputeAvailableMoves().getContextVariationContainer("restore_terrain");
            helper.assertTrue(move != null && move.ability instanceof CrazyDRestoreTerrainAbility
                    && AbilityInput.withConditionCheck(move, user, InputMethod.HOLD), "Restore Terrain refused the hold");
            AbilityInput.keyPress(KEY, move.ability, user, null, InputMethod.HOLD, 0, BufferingState.clickOnly(),
                    move.ability.getAbilityId());
            helper.assertTrue(stand.getCurStandAction() instanceof CrazyDRestoreTerrainAbility.TerrainRestoration,
                    "Restore Terrain did not start");
            helper.runAfterDelay(25, () -> {
                try {
                    int ground = ground(level, area);
                    int bag = user.getInventory().countItem(Items.OAK_SAPLING);
                    helper.assertTrue(level.getBlockState(leaf).is(Blocks.OAK_LEAVES), "The leaf was not restored");
                    helper.assertTrue(ground + bag == 0, "Restored leaf left saplings on ground=" + ground + ", bag=" + bag);
                }
                finally {
                    close.run();
                }
                helper.succeed();
            });
        }
        catch (RuntimeException | Error failure) {
            close.run();
            throw failure;
        }
    }

    private static int ground(ServerLevel level, AABB area) {
        return level.getEntitiesOfClass(ItemEntity.class, area).stream().map(ItemEntity::getItem)
                .filter(stack -> stack.is(Items.OAK_SAPLING)).mapToInt(stack -> stack.getCount()).sum();
    }

    // Use a fresh sequence for just the oak leaf roll. Put the original sequence back without advancing it.
    @SuppressWarnings("unchecked")
    private static void withSaplingDrop(ServerLevel level, BlockAgingData data) {
        var sequences = level.getRandomSequences();
        Map<ResourceLocation, Object> entries;
        try {
            var field = sequences.getClass().getDeclaredField("sequences");
            field.setAccessible(true);
            entries = (Map<ResourceLocation, Object>) field.get(sequences);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        var rule = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean enabled = rule.get();
        var key = ResourceLocation.withDefaultNamespace("blocks/oak_leaves");
        Object previous = entries.remove(key);
        try {
            rule.set(true, level.getServer());
            level.getRandomSequence(key).setSeed(18L);
            data.tick(level);
        }
        finally {
            if (previous == null) entries.remove(key);
            else entries.put(key, previous);
            rule.set(enabled, level.getServer());
        }
    }
}
