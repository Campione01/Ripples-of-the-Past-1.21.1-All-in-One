package rotp.addons.rokakaka;

import static rotp.addons.rokakaka.PlantBlock.*;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.UsableInHand;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlantInteractionGameTests {
    @GameTest(template = "empty")
    public static void goldExperienceAdvancesOnlyOneGraftStep(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        BlockPos pos = test.absolutePos(new BlockPos(2, 2, 2));
        PlantEntity plant = ScarcityAndGraftingGameTests.graft(level, pos, pos.asLong());
        long start = plant.harvestDeadlineGameTime;
        ItemStack bone = new ItemStack(Items.BONE_MEAL);
        test.assertTrue(!BoneMealItem.applyBonemeal(bone, level, pos, player)
                && !bone.isEmpty() && plant.harvestDeadlineGameTime == start, "Vanilla bone meal advanced a graft");
        test.assertTrue(BoneMealItem.applyBonemeal(ItemStack.EMPTY, level, pos, player) && plant.geAccelerated
                && plant.harvestDeadlineGameTime == start - 14_400, "Gold Experience did not shave a fifth");
        BoneMealItem.applyBonemeal(ItemStack.EMPTY, level, pos, player);
        test.assertTrue(plant.harvestDeadlineGameTime == start - 14_400, "Gold Experience advanced the same graft twice");
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(pos, Content.block(SAPLING).defaultBlockState());
        for (int i = 0; i < 10; ++i) BoneMealItem.applyBonemeal(ItemStack.EMPTY, level, pos, player);
        test.assertTrue(level.getBlockState(pos).is(Content.block(LOWER))
                && level.getBlockState(pos.above()).is(Content.block(UPPER)), "Ten growth steps must produce both halves");
        PlantEntity tree = Plants.plant(level, pos);
        long branch = tree.nextBranchGameTime;
        BoneMealItem.applyBonemeal(ItemStack.EMPTY, level, pos.above(), player);
        test.assertTrue(tree.nextFruitGameTime == branch - 7200 && tree.nextBranchGameTime == branch,
                "Fruit acceleration changed branch scarcity");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void loupeOnlyAppraisesAndShearsPreventThorns(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var level = scene.level;
            var user = scene.player(1, 0);
            BlockPos pos = test.absolutePos(new BlockPos(2, 2, 3));
            PlantEntity plant = ScarcityAndGraftingGameTests.tree(level, pos);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Content.item("appraiser_loupe")));
            test.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(user,
                    InteractionHand.MAIN_HAND, pos, hit)).isCanceled() && Plants.appraise(level, pos).getContents()
                    instanceof TranslatableContents text && text.getKey().endsWith(".tree")
                    && plant.getBlockState().getValue(FRUITS) == 2, "Loupe did not examine only the tree");
            float start = user.getHealth();
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(user, InteractionHand.MAIN_HAND, pos, hit));
            test.assertTrue(!plant.getBlockState().getValue(HAS_BRANCH) && user.getHealth() == start,
                    "Shears must harvest the branch safely");
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(user, InteractionHand.MAIN_HAND, pos, hit));
            test.assertTrue(user.getHealth() == start - 1 && plant.getBlockState().getValue(FRUITS) == 1
                    && level.getBlockState(pos.above()).getValue(FRUITS) == 1, "Bare harvest omitted thorns or crown update");
        }
        test.succeed();
    }

    /** They answer in an event, so the core knows them by its tag alone; else the Stand's arms would break them. */
    @GameTest(template = "empty")
    public static void theArmsModeLeavesAnEmptyHandToThePlants(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var level = scene.level;
            var user = scene.player(1, 0);
            BlockPos pos = test.absolutePos(new BlockPos(2, 2, 3));
            var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
            for (String path : List.of(LOWER, UPPER, POT, GRAFT, BURIAL, SHRINE, SAPLING, EMPTY_POT, SOIL)) {
                var state = Content.block(path).defaultBlockState();
                level.setBlock(pos, state.hasProperty(BLESSED) ? Plants.bless(state) : state, Block.UPDATE_CLIENTS);
                user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                boolean answers = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(user,
                        InteractionHand.MAIN_HAND, pos, hit)).isCanceled();
                test.assertTrue(UsableInHand.takesRightClick(user, hit) == answers, path + " answers an empty hand: " + answers);
                user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
                test.assertTrue(!UsableInHand.takesRightClick(user, hit), path + " keeps the click from a sword");
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void softAndWetBubbleSnipsOnceAndFliesOn(GameTestHelper test) {
        if (!ModList.get().isLoaded("rotp_sw")) {
            test.succeed();
            return;
        }
        try (var scene = new FusionScene(test)) {
            var level = scene.level;
            var user = scene.player(2, 0);
            user.setYRot(0);
            user.setXRot(0);
            var stand = StandType.fromId(ResourceLocation.fromNamespaceAndPath("rotp_sw", "soft_and_wet"));
            var power = PowerClass.STAND.attachGet(user);
            test.assertTrue(stand != null && StandPowerTransitions.insert(power, new StandInstance(stand)).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not give Soft and Wet");
            BlockPos pos = test.absolutePos(new BlockPos(2, 2, 4));
            PlantEntity tree = ScarcityAndGraftingGameTests.tree(level, pos);
            float health = user.getHealth();
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(Plants.BUBBLE).orElseThrow();
            Projectile bubble = (Projectile) type.create(level);
            CompoundTag tag = bubble.saveWithoutId(new CompoundTag());
            tag.putInt("Kind", 3);
            bubble.load(tag);
            bubble.setOwner(user);
            bubble.setPos(pos.getX() + 0.5, pos.getY() + 0.5 - bubble.getBbHeight() / 2.0, pos.getZ() - 0.01);
            bubble.setDeltaMovement(0, 0, 0.5);
            bubble.tick();
            test.assertTrue(ScarcityAndGraftingGameTests.drops(level, pos, Content.item("rokakaka_branch")) == 1,
                    "ITEMS bubble did not snip the branch at the hit point");
            bubble.tick();
            bubble.tick();
            test.assertTrue(bubble.isAlive() && !tree.getBlockState().getValue(HAS_BRANCH)
                    && tree.getBlockState().getValue(FRUITS) == 2 && user.getHealth() == health,
                    "Repeated contact popped the bubble, took fruit, or caused thorns");
        }
        test.succeed();
    }
}
