package rotp.addons.rokakaka;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BurialGameTests {
    @GameTest(template = "empty")
    public static void burialConservesNutrition(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos pos = test.absolutePos(new BlockPos(2, 1, 2));
        Player user = test.makeMockPlayer(GameType.SURVIVAL);
        level.setBlockAndUpdate(pos, Plants.bless(Content.block(PlantBlock.BURIAL).defaultBlockState()));
        PlantEntity plant = Plants.plant(level, pos);
        ItemStack apple = new ItemStack(Items.APPLE, 2), berries = new ItemStack(Items.SWEET_BERRIES);
        test.assertTrue(Plants.bury(level, plant, user, apple) && !Plants.bury(level, plant, user, apple)
                && apple.getCount() == 1 && plant.burialDeadline == 0, "Burial needs two different fruits");
        test.assertTrue(Plants.bury(level, plant, user, berries) && berries.isEmpty()
                && plant.burialDeadline == level.getGameTime() + 12_000L
                && !Plants.bury(level, plant, user, ItemStack.EMPTY), "Burial timer did not start or paid early");
        var saved = plant.saveWithoutMetadata(level.registryAccess());
        plant.loadWithComponents(saved, level.registryAccess());
        List<ItemStack> recovered = Block.getDrops(plant.getBlockState(), level, pos, plant);
        test.assertTrue(recovered.size() == 3 && recovered.stream().anyMatch(s -> s.is(Items.APPLE))
                && recovered.stream().anyMatch(s -> s.is(Items.SWEET_BERRIES)), "Breaking the soil lost the buried fruit");
        plant.burialDeadline = level.getGameTime();
        test.assertTrue(Plants.bury(level, plant, user, ItemStack.EMPTY) && !Plants.bury(level, plant, user, ItemStack.EMPTY),
                "Mature burial must pay once");
        var fruit = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(0.5)).stream()
                .map(ItemEntity::getItem).filter(s -> s.is(Content.item("fused_citrus"))).toList();
        test.assertTrue(fruit.size() == 1 && fruit.getFirst().getCount() == 2, "Expected two citrus");
        var food = fruit.getFirst().get(DataComponents.FOOD);
        test.assertTrue(food != null && food.nutrition() == 3 && food.saturation() == 1.0F && food.effects().isEmpty(),
                "Each citrus must contain only the floored mean of both food values");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void burialRejectsRareAndEffectFoods(GameTestHelper test) {
        for (var item : List.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.CHORUS_FRUIT,
                Content.item("rokakaka_fruit"), Content.item("new_rokakaka_fruit"), Content.item("fused_citrus"))) {
            test.assertTrue(!Plants.buriable(new ItemStack(item)), "Forbidden fruit accepted");
        }
        ItemStack tainted = new ItemStack(Items.APPLE);
        tainted.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(4)
                .effect(() -> new MobEffectInstance(MobEffects.POISON, 80), 1F).build());
        test.assertTrue(!Plants.buriable(tainted) && Plants.buriable(new ItemStack(Items.GLOW_BERRIES))
                && Plants.buriable(new ItemStack(Items.MELON_SLICE)), "Effect exclusion or fruit tag failed");
        test.succeed();
    }
}
